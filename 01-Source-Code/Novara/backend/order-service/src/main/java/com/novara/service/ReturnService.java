package com.novara.service;

import com.novara.api.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReturnService {

  private final JdbcTemplate db;
  private final LoyaltyService loyalty;
  private final org.springframework.context.ApplicationContext context;
  private final OperationLocks locks;

  public ReturnService(JdbcTemplate db,LoyaltyService loyalty,org.springframework.context.ApplicationContext context,OperationLocks locks) {
    this.db = db;
    this.loyalty=loyalty;
    this.context=context; this.locks=locks;
  }

  public record ItemRequest(Long orderItemId, int quantity) {}

  public record ApplicationRequest(String reason, String explanation, List<ItemRequest> items) {}

  public record Application(
    long id,
    long orderId,
    Long customerId,
    String orderNumber,
    String status,
    String reason,
    String explanation,
    String decisionNote,
    BigDecimal refundAmount,
    Instant createdAt,
    List<Map<String, Object>> items,
    List<Map<String, Object>> history,
    String stockReceiptStatus
  ) {}

  @Transactional
  public Application submit(long customerId, long orderId, ApplicationRequest request) {
    var order = db
      .query(
        "SELECT o.id,o.number,o.status,o.customer_id,p.id AS payment_id,p.status AS payment_status FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.id=? FOR UPDATE",
        (rs, n) ->
          Map.of(
            "id",
            rs.getLong("id"),
            "number",
            rs.getString("number"),
            "status",
            rs.getString("status"),
            "customer",
            rs.getLong("customer_id"),
            "paymentId",
            rs.getLong("payment_id"),
            "paymentStatus",
            rs.getString("payment_status")
          ),
        orderId
      )
      .stream()
      .findFirst()
      .orElseThrow(() -> ApiException.missing("Order"));
    if (((Number) order.get("customer")).longValue() != customerId) throw ApiException.missing("Order");
    if (!"PAID".equals(order.get("paymentStatus"))) throw ApiException.conflict(
      "Only successfully paid orders are eligible for a refund"
    );
    if (
      !Set.of("DELIVERED", "SHIPPED", "PROCESSING").contains(order.get("status"))
    ) throw ApiException.conflict("This order is not eligible for a return application");
    if (request.items() == null || request.items().isEmpty()) throw ApiException.bad(
      "Select at least one order item"
    );
    if (request.reason() == null || request.reason().isBlank()) throw ApiException.bad(
      "A return reason is required"
    );
    Set<Long> unique = new HashSet<>();
    BigDecimal amount = BigDecimal.ZERO;
    var selected = new ArrayList<Map<String, Object>>();
    for (var requested : request.items()) {
      if (
        requested == null ||
        requested.orderItemId() == null ||
        requested.quantity() < 1 ||
        !unique.add(requested.orderItemId())
      ) throw ApiException.bad("Return items and quantities are invalid");
      var row = db
        .query(
        "SELECT oi.id,oi.product_name,oi.sku,oi.quantity,oi.unit_price,oi.discount FROM order_items oi WHERE oi.id=? AND oi.order_id=?",
          (rs, n) ->
            Map.<String, Object>of(
              "id",
              rs.getLong("id"),
              "name",
              rs.getString("product_name"),
              "sku",
              rs.getString("sku"),
              "ordered",
              rs.getInt("quantity"),
            "price",
            rs.getBigDecimal("unit_price"),
            "discount",rs.getBigDecimal("discount")
            ),
          requested.orderItemId(),
          orderId
        )
        .stream()
        .findFirst()
        .orElseThrow(() -> ApiException.bad("Selected product does not belong to this order"));
      int already = db.queryForObject(
      "SELECT COALESCE(SUM(ri.quantity),0) FROM return_items ri JOIN return_applications ra ON ra.id=ri.application_id WHERE ri.order_item_id=? AND ra.status IN ('REQUESTED','UNDER_REVIEW','APPROVED','REFUND_PROCESSING','REFUND_FAILED','REFUNDED')",
        Integer.class,
        requested.orderItemId()
      );
      if (
        requested.quantity() > ((Number) row.get("ordered")).intValue() - already
      ) throw ApiException.conflict("Requested quantity exceeds the remaining returnable quantity");
      int ordered=((Number)row.get("ordered")).intValue();
      BigDecimal net=((BigDecimal)row.get("price")).multiply(BigDecimal.valueOf(ordered)).subtract((BigDecimal)row.get("discount"));
      BigDecimal line=net.multiply(BigDecimal.valueOf(already+requested.quantity())).divide(BigDecimal.valueOf(ordered),2,RoundingMode.DOWN).subtract(net.multiply(BigDecimal.valueOf(already)).divide(BigDecimal.valueOf(ordered),2,RoundingMode.DOWN));
      amount = amount.add(line);
      var selectedItem = new HashMap<>(row);
      selectedItem.put("quantity", requested.quantity());
      selectedItem.put("lineTotal", line);
      selected.add(selectedItem);
    }
    BigDecimal alreadyRefunded = db.queryForObject(
      "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE payment_id=? AND status='COMPLETED'",
      BigDecimal.class,
      order.get("paymentId")
    );
    BigDecimal paid = db.queryForObject(
      "SELECT amount FROM payments WHERE id=?",
      BigDecimal.class,
      order.get("paymentId")
    );
    if (alreadyRefunded.add(amount).compareTo(paid) > 0) throw ApiException.conflict(
      "Refund would exceed the amount paid"
    );
    db.update(
      "INSERT INTO return_applications(order_id,customer_id,status,reason,explanation,refund_amount,created_at,updated_at) VALUES(?,?,'REQUESTED',?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
      orderId,
      customerId,
      request.reason().trim(),
      limit(request.explanation(), 1000),
      amount.setScale(2, RoundingMode.HALF_UP)
    );
    long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    for (var item : selected)
      db.update(
      "INSERT INTO return_items(application_id,order_item_id,product_name,sku,quantity,unit_price,line_amount) VALUES(?,?,?,?,?,?,?)",
        id,
        item.get("id"),
        item.get("name"),
        item.get("sku"),
        item.get("quantity"),
      item.get("price"),item.get("lineTotal")
      );
    history(id, "REQUESTED", customerId, request.explanation());
    return get(id, customerId, false);
  }

  @Transactional(readOnly = true)
  public List<Application> customer(long customerId) {
    return ids("SELECT id FROM return_applications WHERE customer_id=? ORDER BY created_at DESC", customerId)
      .stream()
      .map(id -> get(id, customerId, false))
      .toList();
  }

  @Transactional(readOnly = true)
  public List<Application> all(String status) {
    if (status == null || status.isBlank()) return ids(
      "SELECT id FROM return_applications ORDER BY created_at DESC LIMIT 100"
    )
      .stream()
      .map(id -> get(id, null, true))
      .toList();
    return ids("SELECT id FROM return_applications WHERE status=? ORDER BY created_at DESC LIMIT 100", status)
      .stream()
      .map(id -> get(id, null, true))
      .toList();
  }

  @Transactional(readOnly = true)
  public Application get(long id, Long customerId, boolean admin) {
    var rows = db.query(
      "SELECT ra.*,o.number FROM return_applications ra JOIN orders o ON o.id=ra.order_id WHERE ra.id=?" +
        (admin ? "" : " AND ra.customer_id=?"),
      (rs, n) -> new Object[] {
        rs.getLong("id"),
        rs.getLong("order_id"),
        rs.getLong("customer_id"),
        rs.getString("number"),
        rs.getString("status"),
        rs.getString("reason"),
        rs.getString("explanation"),
        rs.getString("decision_note"),
        rs.getBigDecimal("refund_amount"),
        rs.getTimestamp("created_at").toInstant(),
      },
      admin ? new Object[] { id } : new Object[] { id, customerId }
    );
    if (rows.isEmpty()) throw ApiException.missing("Return application");
    Object[] r = rows.get(0);
    var items = db.queryForList(
      "SELECT product_name AS name,sku,quantity,unit_price AS unitPrice,line_amount AS lineTotal FROM return_items WHERE application_id=? ORDER BY id",
      id
    );
    return new Application(
      (long) r[0],
      (long) r[1],
      (long) r[2],
      (String) r[3],
      (String) r[4],
      (String) r[5],
      (String) r[6],
      (String) r[7],
      (BigDecimal) r[8],
      (Instant) r[9],
      items,
      db.queryForList(
        "SELECT status,note,created_at AS createdAt FROM return_history WHERE application_id=? ORDER BY id",
        id
      ),
      db.queryForObject("SELECT stock_receipt_status FROM return_applications WHERE id=?",String.class,id)
    );
  }

  @Transactional
  public Application decide(long id, long actorId, String decision, String note) {
    var current = db
      .query(
        "SELECT status,order_id FROM return_applications WHERE id=? FOR UPDATE",
        (rs, n) -> new String[] { rs.getString(1), rs.getString(2) },
        id
      )
      .stream()
      .findFirst()
      .orElseThrow(() -> ApiException.missing("Return application"));
    if (!"REQUESTED".equals(current[0]) && !"UNDER_REVIEW".equals(current[0])) throw ApiException.conflict(
      "This application has already been decided"
    );
    if (!Set.of("APPROVED", "REJECTED", "UNDER_REVIEW").contains(decision)) throw ApiException.bad(
      "Unsupported decision"
    );
    if (note == null || note.isBlank()) throw ApiException.bad("A review note is required");
    db.update(
      "UPDATE return_applications SET status=?,decision_note=?,reviewed_by=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?",
      decision,
      limit(note, 1000),
      actorId,
      id
    );
    history(id, decision, actorId, note);
    return get(id, null, true);
  }

  public Application refund(long id, long actorId) {
    Application application = get(id, null, true);
    try (var guard = locks.acquire("payment-order:" + application.orderId())) {
      application = get(id, null, true);
      if (application.status().equals("REFUNDED")) return application;
      if (!Set.of("APPROVED", "REFUND_PROCESSING", "REFUND_FAILED").contains(application.status()))
        throw ApiException.conflict("Approve the return before issuing a refund");
      String method = db.queryForObject("SELECT method FROM payments WHERE order_id=?", String.class, application.orderId());
      if (!"PAYPAL".equals(method)) throw ApiException.conflict("Historical payments cannot be refunded through PayPal; no provider funds were collected");
      db.update("UPDATE return_applications SET status='REFUND_PROCESSING',updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
      try {
        String reference = context.getBean(PayPalService.class).refundLocked(application.orderId(), "return:" + id, application.refundAmount());
        return context.getBean(ReturnService.class).finishRefund(id, actorId, reference);
      } catch (ApiException e) {
        if (db.queryForObject("SELECT COUNT(*) FROM paypal_refunds WHERE operation_key=? AND state IN ('FAILED','REVIEW')", Long.class, "return:" + id) > 0)
          db.update("UPDATE return_applications SET status='REFUND_FAILED',updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
        throw e;
      }
    }
  }

  @Transactional
  public Application finishRefund(long id, long actorId, String reference) {
    var current = db
      .query(
        "SELECT status,order_id FROM return_applications WHERE id=? FOR UPDATE",
        (rs, n) -> new String[] { rs.getString(1), rs.getString(2) },
        id
      )
      .stream()
      .findFirst()
      .orElseThrow(() -> ApiException.missing("Return application"));
    if ("REFUNDED".equals(current[0])) return get(id, null, true);
    if (!Set.of("APPROVED", "REFUND_PROCESSING", "REFUND_FAILED").contains(current[0])) throw ApiException.conflict(
      "Approve the return before issuing a refund"
    );
    processRefund(id, Long.parseLong(current[1]), actorId, reference);
    return get(id, null, true);
  }

  private void processRefund(long applicationId, long orderId, long actorId, String reference) {
    var payment = db
      .query(
        "SELECT p.id,p.amount,p.status FROM payments p WHERE p.order_id=? FOR UPDATE",
        (rs, n) -> new Object[] { rs.getLong(1), rs.getBigDecimal(2), rs.getString(3) },
        orderId
      )
      .get(0);
    BigDecimal amount = db.queryForObject(
      "SELECT refund_amount FROM return_applications WHERE id=?",
      BigDecimal.class,
      applicationId
    );
    BigDecimal refunded = db.queryForObject(
      "SELECT COALESCE(SUM(amount),0) FROM refunds WHERE payment_id=? AND status='COMPLETED'",
      BigDecimal.class,
      payment[0]
    );
    if (!Set.of("PAID", "REFUNDED").contains(payment[2])) throw ApiException.conflict("Payment is not eligible for a refund");
    if (
      amount.signum() <= 0 || refunded.add(amount).compareTo((BigDecimal) payment[1]) > 0
    ) throw ApiException.conflict("Refund exceeds the amount paid");
    db.update("INSERT INTO refunds(application_id,payment_id,amount,reference,status,created_at) VALUES(?,?,?,?,'PROCESSING',UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE reference=VALUES(reference)", applicationId, payment[0], amount, reference);
    db.update(
      "UPDATE refunds SET status='COMPLETED',completed_at=UTC_TIMESTAMP(6) WHERE application_id=?",
      applicationId
    );
    db.update(
      "UPDATE return_applications SET status='REFUNDED',updated_at=UTC_TIMESTAMP(6) WHERE id=?",
      applicationId
    );
    BigDecimal totalRefunded = refunded.add(amount);
    long customer=db.queryForObject("SELECT customer_id FROM orders WHERE id=?",Long.class,orderId);
    loyalty.reverse(customer,orderId,applicationId,totalRefunded,(BigDecimal)payment[1]);
    if (totalRefunded.compareTo((BigDecimal) payment[1]) >= 0) db.update(
      "UPDATE payments SET status='REFUNDED' WHERE id=?",
      payment[0]
    );
    db.update(
      "INSERT INTO payment_events(payment_id,status,note,created_at) VALUES(?,?,?,UTC_TIMESTAMP(6))",
      payment[0],
      totalRefunded.compareTo((BigDecimal) payment[1]) >= 0 ? "REFUNDED" : payment[2],
      "PayPal Sandbox refund verified: " + reference
    );
    history(applicationId, "REFUNDED", actorId, "PayPal Sandbox refund verified");
  }

  private void history(long id, String status, long actor, String note) {
    db.update(
      "INSERT INTO return_history(application_id,status,actor_id,note,correlation_id,created_at) VALUES(?,?,?,?,?,UTC_TIMESTAMP(6))",
      id,
      status,
      actor,
      limit(note, 1000),
      org.slf4j.MDC.get("correlationId")
    );
    long historyId=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
    db.update("INSERT INTO notifications(event_key,order_id,customer_id,recipient,type,note) SELECT ?,o.id,o.customer_id,o.customer_email,?,? FROM return_applications r JOIN orders o ON o.id=r.order_id WHERE r.id=?","return-history:"+historyId,"RETURN_"+status,note,id);
  }

  private List<Long> ids(String sql, Object... args) {
    return db.query(sql, (rs, n) -> rs.getLong(1), args);
  }

  private static String limit(String s, int n) {
    return s == null ? null : s.substring(0, Math.min(s.length(), n));
  }
}
