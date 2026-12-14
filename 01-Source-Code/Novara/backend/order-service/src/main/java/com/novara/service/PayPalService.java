package com.novara.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.novara.api.*;
import com.novara.api.Views.OrderView;
import com.novara.domain.Model.*;
import java.math.BigDecimal;
import java.net.URI;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class PayPalService {
  private final JdbcTemplate db;
  private final PayPalClient paypal;
  private final OrderService orders;
  private final OperationLocks locks;
  private final ApplicationContext context;
  private final String storefront;

  public PayPalService(JdbcTemplate db, PayPalClient paypal, OrderService orders, OperationLocks locks,
      ApplicationContext context, @Value("${PAYPAL_STOREFRONT_URL:http://localhost:15174}") String storefront) {
    this.db = db; this.paypal = paypal; this.orders = orders; this.locks = locks; this.context = context;
    URI origin = URI.create(storefront);
    if (origin.getHost() == null || origin.getQuery() != null || origin.getFragment() != null
        || origin.getUserInfo() != null || !(origin.getScheme().equals("https")
        || (origin.getScheme().equals("http") && Set.of("localhost", "127.0.0.1").contains(origin.getHost()))))
      throw new IllegalArgumentException("PAYPAL_STOREFRONT_URL must be an HTTPS origin or local HTTP origin");
    this.storefront = storefront.replaceAll("/+$", "");
  }

  public record Checkout(long orderId, String status, String approvalUrl) {}

  public Checkout start(long id, long customer) {
    orders.get(id, customer, false); // ownership checked before any provider action
    try (var guard = locks.acquire("payment-order:" + id)) {
      OrderView order = orders.get(id, customer, false);
      requirePayPal(order);
      if (order.payment().status() == PaymentStatus.PAID) return new Checkout(id, "COMPLETED", null);
      if (order.status() != OrderStatus.PENDING || order.operationPending()
          || order.payment().status() != PaymentStatus.PENDING)
        throw ApiException.conflict("This order is not awaiting PayPal approval");
      paypal.requireConfigured();
      db.update("INSERT IGNORE INTO paypal_checkouts(order_id,create_key,capture_key,state) VALUES(?,?,?,'CREATING')",
          id, UUID.randomUUID().toString(), UUID.randomUUID().toString());
      var row = row(id);
      if (row.get("provider_order_id") == null) {
        // PayPal keeps standard Orders idempotency keys for six hours. Never recreate an ambiguous older request.
        if (olderThan(row.get("created_at"), Duration.ofHours(5))) {
          state(id, "REVIEW"); throw ApiException.conflict("Payment creation needs administrator review; no new charge was attempted");
        }
        JsonNode result = paypal.post("/v2/checkout/orders", Map.of(
            "intent", "CAPTURE",
            "purchase_units", List.of(Map.of("reference_id", Long.toString(id), "custom_id", Long.toString(id),
                "invoice_id", order.number(), "amount", Map.of("currency_code", "USD", "value", order.total().toPlainString()))),
            "payment_source", Map.of("paypal", Map.of("experience_context", Map.of(
                "brand_name", "NOVARA", "user_action", "PAY_NOW", "shipping_preference", "NO_SHIPPING",
                "return_url", storefront + "/checkout/paypal?order=" + id,
                "cancel_url", storefront + "/checkout/paypal?order=" + id + "&cancel=1")))),
            row.get("create_key").toString());
        String providerId = safeId(result.path("id").asText());
        String approval = null;
        for (JsonNode link : result.path("links")) {
          if (Set.of("payer-action", "approve").contains(link.path("rel").asText())) approval = link.path("href").asText();
        }
        if (approval == null) throw PayPalClient.unavailable();
        URI url = URI.create(approval);
        if (!"https".equals(url.getScheme()) || !"www.sandbox.paypal.com".equals(url.getHost()))
          throw PayPalClient.unavailable();
        db.update("UPDATE paypal_checkouts SET provider_order_id=?,approval_url=?,state='CREATED' WHERE order_id=?",
            providerId, approval, id);
        row = row(id);
      }
      if (!Set.of("CREATED", "CAPTURE_REQUESTED", "COMPLETED").contains(row.get("state")))
        throw ApiException.conflict("This payment cannot be restarted. Check the order status.");
      return new Checkout(id, row.get("state").toString(), (String)row.get("approval_url"));
    }
  }

  public OrderView capture(long id, long customer, String token) {
    orders.get(id, customer, false);
    try (var guard = locks.acquire("payment-order:" + id)) {
      var row = row(id);
      if (!Objects.equals(row.get("provider_order_id"), token)) throw ApiException.bad("PayPal order does not match this checkout");
      var order = orders.get(id, customer, false);
      if (order.operationPending() || order.status() == OrderStatus.CANCELLED)
        throw ApiException.conflict("This order is being cancelled or recovered");
      syncLocked(id, true);
      return orders.get(id, customer, false);
    }
  }

  public OrderView status(long id, long customer) {
    orders.get(id, customer, false);
    try (var guard = locks.acquire("payment-order:" + id)) {
      if (!db.queryForList("SELECT order_id FROM paypal_checkouts WHERE order_id=?", id).isEmpty()) syncLocked(id, false);
      return orders.get(id, customer, false);
    }
  }

  /** Caller holds the shared payment lock, including when cancelling an order. */
  void syncLocked(long id, boolean captureApproved) {
    var row = row(id);
    String state = row.get("state").toString();
    if (Set.of("CANCELLED", "DENIED", "REVIEW").contains(state) || row.get("provider_order_id") == null) return;
    var order = orders.get(id, 0L, true);
    if (order.status() == OrderStatus.CANCELLED || order.payment().status() == PaymentStatus.REFUNDED) return;
    JsonNode providerOrder = paypal.get("/v2/checkout/orders/" + safeId(row.get("provider_order_id").toString()));
    verifyOrder(providerOrder, id, order.total());
    JsonNode capture = providerOrder.path("purchase_units").path(0).path("payments").path("captures").path(0);
    if (capture.isMissingNode() && (state.equals("CAPTURE_REQUESTED")
        || (captureApproved && "APPROVED".equals(providerOrder.path("status").asText())))) {
      if (row.get("capture_started_at") != null && olderThan(row.get("capture_started_at"), Duration.ofHours(5))) {
        state(id, "REVIEW"); throw ApiException.conflict("Payment capture needs review; it was not charged again");
      }
      db.update("UPDATE paypal_checkouts SET state='CAPTURE_REQUESTED',capture_started_at=COALESCE(capture_started_at,UTC_TIMESTAMP(6)) WHERE order_id=?", id);
      try {
        providerOrder = paypal.post("/v2/checkout/orders/" + safeId(row.get("provider_order_id").toString()) + "/capture",
            Map.of(), row.get("capture_key").toString());
      } catch (PayPalClient.ProviderException e) {
        if (Set.of("INSTRUMENT_DECLINED", "TRANSACTION_REFUSED", "PAYER_CANNOT_PAY", "MAX_NUMBER_OF_PAYMENT_ATTEMPTS_EXCEEDED").contains(e.issue)) {
          orders.recordPayPalFailure(id); return;
        }
        if (!"ORDER_ALREADY_CAPTURED".equals(e.issue)) throw e;
        providerOrder = paypal.get("/v2/checkout/orders/" + safeId(row.get("provider_order_id").toString()));
      }
      verifyOrder(providerOrder, id, order.total());
      capture = providerOrder.path("purchase_units").path(0).path("payments").path("captures").path(0);
    }
    if (!capture.isMissingNode()) {
      if (providerOrder.path("purchase_units").path(0).path("payments").path("captures").size() != 1 || !capture.path("final_capture").asBoolean())
        throw ApiException.conflict("Unexpected PayPal capture structure; payment requires review");
      String captureId = safeId(capture.path("id").asText());
      // Fetch the capture directly: do not trust a callback, browser status, or stale order summary.
      JsonNode confirmed = paypal.get("/v2/payments/captures/" + captureId);
      verifyAmount(confirmed.path("amount"), order.total());
      String linkedOrder = confirmed.path("supplementary_data").path("related_ids").path("order_id").asText();
      if (!linkedOrder.equals(row.get("provider_order_id"))) throw ApiException.conflict("PayPal capture order mismatch");
      if (row.get("capture_id") != null && !captureId.equals(row.get("capture_id"))) throw ApiException.conflict("PayPal capture mismatch");
      db.update("UPDATE paypal_checkouts SET capture_id=? WHERE order_id=?", captureId, id);
      String status = confirmed.path("status").asText();
      if (status.equals("COMPLETED")) orders.recordPayPalCapture(id, captureId);
      else if (Set.of("DECLINED", "DENIED", "FAILED").contains(status)) orders.recordPayPalFailure(id);
      else if (status.equals("REFUNDED")) orders.recordPayPalRefund(id, "PayPal confirmed a full refund");
    } else if ("VOIDED".equals(providerOrder.path("status").asText())) orders.recordPayPalFailure(id);
    db.update("UPDATE paypal_checkouts SET next_sync_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 60 SECOND) WHERE order_id=?", id);
  }

  public static void verifyOrder(JsonNode order, long id, BigDecimal total) {
    var units = order.path("purchase_units");
    if (units.size() != 1 || !Long.toString(id).equals(units.path(0).path("custom_id").asText())
        || !"CAPTURE".equals(order.path("intent").asText())) throw ApiException.conflict("PayPal order verification failed");
    verifyAmount(units.path(0).path("amount"), total);
  }

  public static void verifyAmount(JsonNode amount, BigDecimal total) {
    try {
      if (!"USD".equals(amount.path("currency_code").asText())
          || new BigDecimal(amount.path("value").asText()).compareTo(total) != 0)
        throw ApiException.conflict("PayPal amount or currency does not match the order");
    } catch (NumberFormatException e) { throw ApiException.conflict("Invalid PayPal amount"); }
  }

  /** Cancellation must settle an uncertain capture before restoring stock or claiming a refund. */
  void beforeCancel(long id) {
    var order = orders.get(id, 0L, true);
    if (order.payment().method() != PaymentMethod.PAYPAL) return;
    if (!db.queryForList("SELECT order_id FROM paypal_checkouts WHERE order_id=?", id).isEmpty()) {
      var row = row(id);
      if (row.get("state").equals("REVIEW")) throw ApiException.conflict("Resolve this payment with PayPal before cancelling");
      syncLocked(id, false);
    }
    order = orders.get(id, 0L, true);
    if (order.payment().status() == PaymentStatus.PAID) refundLocked(id, "cancel:" + id, order.total());
    else if (!db.queryForList("SELECT order_id FROM paypal_checkouts WHERE order_id=? AND state='CAPTURE_REQUESTED'", id).isEmpty())
      throw ApiException.conflict("PayPal is still confirming this payment. Cancellation will be retried automatically.");
    state(id, "CANCELLED");
  }

  /** Stable, durable request key; callers serialize all refunds for this order using payment-order lock. */
  String refundLocked(long id, String operation, BigDecimal amount) {
    var order = orders.get(id, 0L, true); requirePayPal(order);
    var payment = row(id);
    if (payment.get("capture_id") == null) throw ApiException.conflict("No verified PayPal capture is available to refund");
    var existing = db.queryForList("SELECT * FROM paypal_refunds WHERE operation_key=?", operation);
    if (existing.isEmpty()) {
      BigDecimal committed = db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM paypal_refunds WHERE order_id=? AND state<>'FAILED'", BigDecimal.class, id);
      if (amount.signum() <= 0 || committed.add(amount).compareTo(order.total()) > 0) throw ApiException.conflict("Refund exceeds the captured amount");
      db.update("INSERT INTO paypal_refunds(operation_key,order_id,request_key,amount,state) VALUES(?,?,?,?,'REQUESTED')",
          operation, id, UUID.randomUUID().toString(), amount);
    }
    var refund = db.queryForMap("SELECT * FROM paypal_refunds WHERE operation_key=?", operation);
    if (((BigDecimal)refund.get("amount")).compareTo(amount) != 0) throw ApiException.conflict("Refund request amount changed");
    if (refund.get("state").equals("COMPLETED")) return refund.get("provider_refund_id").toString();
    if (refund.get("state").equals("FAILED")) throw ApiException.conflict("PayPal rejected this refund; administrator review is required");
    JsonNode result;
    if (refund.get("provider_refund_id") != null) result = paypal.get("/v2/payments/refunds/" + safeId(refund.get("provider_refund_id").toString()));
    else {
      if (olderThan(refund.get("created_at"), Duration.ofHours(5))) {
        db.update("UPDATE paypal_refunds SET state='REVIEW' WHERE operation_key=?", operation);
        throw ApiException.conflict("This uncertain refund requires PayPal review; a duplicate refund was not sent");
      }
      try {
        result = paypal.post("/v2/payments/captures/" + safeId(payment.get("capture_id").toString()) + "/refund",
            Map.of("amount", Map.of("currency_code", "USD", "value", amount.toPlainString())), refund.get("request_key").toString());
      } catch (PayPalClient.ProviderException e) {
        if (Set.of("CAPTURE_FULLY_REFUNDED", "REFUND_AMOUNT_EXCEEDED", "REFUND_NOT_ALLOWED").contains(e.issue))
          db.update("UPDATE paypal_refunds SET state='REVIEW' WHERE operation_key=?", operation);
        throw e;
      }
    }
    verifyAmount(result.path("amount"), amount);
    String refundId = safeId(result.path("id").asText()), status = result.path("status").asText();
    db.update("UPDATE paypal_refunds SET provider_refund_id=?,state=? WHERE operation_key=?", refundId,
        status.equals("COMPLETED") ? "COMPLETED" : Set.of("FAILED", "CANCELLED").contains(status) ? "FAILED" : "PENDING", operation);
    if (!status.equals("COMPLETED")) throw ApiException.conflict("PayPal has not completed the refund yet. Its status will be checked again.");
    return refundId;
  }

  private Map<String,Object> row(long id) {
    return db.queryForList("SELECT * FROM paypal_checkouts WHERE order_id=?", id).stream().findFirst()
        .orElseThrow(() -> ApiException.missing("PayPal checkout"));
  }
  private void state(long id, String state) { db.update("UPDATE paypal_checkouts SET state=? WHERE order_id=?", state, id); }
  private static boolean olderThan(Object timestamp, Duration age) { return (timestamp instanceof Timestamp t ? t.toInstant() : ((LocalDateTime)timestamp).toInstant(ZoneOffset.UTC)).isBefore(Instant.now().minus(age)); }
  private static String safeId(String value) {
    if (!value.matches("[A-Za-z0-9]{5,64}")) throw ApiException.conflict("Invalid PayPal identifier"); return value;
  }
  private static void requirePayPal(OrderView order) {
    if (order.payment().method() != PaymentMethod.PAYPAL) throw ApiException.conflict("This historical payment is not a PayPal transaction");
  }

  @Scheduled(fixedDelayString="${app.paypal-sync-ms:30000}", scheduler="paypalScheduler")
  public void recover() {
    for (var item : db.queryForList("SELECT pc.order_id,o.customer_id,pc.created_at,pc.state FROM paypal_checkouts pc JOIN orders o ON o.id=pc.order_id WHERE pc.state IN ('CREATING','CREATED','CAPTURE_REQUESTED','DENIED') AND o.operation_pending=0 AND pc.next_sync_at<=UTC_TIMESTAMP(6) ORDER BY pc.next_sync_at LIMIT 20")) {
      long id = ((Number)item.get("order_id")).longValue();
      try {
        if (item.get("state").equals("DENIED") || (Set.of("CREATING", "CREATED").contains(item.get("state")) && olderThan(item.get("created_at"), Duration.ofHours(3))))
          orders.cancel(id, "Unpaid PayPal checkout closed", ((Number)item.get("customer_id")).longValue(), true);
        else try (var guard = locks.acquire("payment-order:" + id)) { syncLocked(id, true); }
      } catch (Exception e) {
        db.update("UPDATE paypal_checkouts SET next_sync_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 60 SECOND) WHERE order_id=?", id);
        org.slf4j.LoggerFactory.getLogger(getClass()).warn("PAYPAL_RECOVERY_PENDING order={} type={}", id, e.getClass().getSimpleName());
      }
    }
    for (var item : db.queryForList("SELECT ra.id,ra.reviewed_by FROM return_applications ra JOIN paypal_refunds pr ON pr.operation_key=CONCAT('return:',ra.id) WHERE ra.status IN ('APPROVED','REFUND_PROCESSING','REFUND_FAILED') AND pr.state IN ('REQUESTED','PENDING','COMPLETED') LIMIT 10")) {
      try { context.getBean(ReturnService.class).refund(((Number)item.get("id")).longValue(), ((Number)item.get("reviewed_by")).longValue()); }
      catch (Exception ignored) { /* durable operation is retried; no provider payload is logged */ }
    }
  }
}
