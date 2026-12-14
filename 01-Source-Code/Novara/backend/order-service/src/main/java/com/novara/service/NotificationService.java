package com.novara.service;

import com.novara.api.ApiException;
import com.novara.remote.UserClient;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Service
public class NotificationService {

  private final JdbcTemplate db;
  private final GmailSender gmail;
  private final boolean enabled, live;
  private final String testRecipient, storeUrl;
  private final UserClient users;
  private final Timestamp sendAfter;

  public NotificationService(
    JdbcTemplate db,
    GmailSender gmail,
    @Value("${MAIL_DELIVERY_ENABLED:false}") boolean enabled,
    @Value("${MAIL_LIVE_ENABLED:false}") boolean live,
    @Value("${MAIL_TEST_RECIPIENT:}") String testRecipient,
    @Value("${MAIL_STOREFRONT_URL:http://localhost:15174}") String storeUrl,
    UserClient users,
    @Value("${MAIL_SEND_AFTER:1970-01-01T00:00:00Z}") String sendAfter
  ) {
    this.db = db;
    this.gmail = gmail;
    this.enabled = enabled;
    this.live = live;
    this.testRecipient = testRecipient;
    this.storeUrl = storeUrl;
    this.users = users;
    this.sendAfter = Timestamp.from(Instant.parse(sendAfter));
  }

  public Map<String, Object> configuration() {
    return Map.of(
      "configured",
      gmail.configured(),
      "enabled",
      enabled,
      "live",
      live,
      "testRecipient",
      testRecipient
    );
  }

  public void sendControlledTest(long id) {
    if(testRecipient.isBlank())throw ApiException.conflict("MAIL_TEST_RECIPIENT is not configured");
    var rows=db.queryForList("SELECT * FROM notifications WHERE id=?",id);
    if(rows.isEmpty())throw ApiException.missing("Notification");
    var row=rows.getFirst();
    try{gmail.send("test-"+id,testRecipient,"NOVARA controlled test · "+subject(row.get("type").toString()),html(row));}
    catch(IllegalStateException e){db.update("UPDATE notifications SET status='FAILED',attempts=attempts+1,error=? WHERE id=?",e.getMessage(),id);throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY,e.getMessage());}
    db.update("UPDATE notifications SET status='TEST_SENT',attempts=attempts+1,sent_at=UTC_TIMESTAMP(6),delivered_to=?,error=NULL WHERE id=?",testRecipient,id);
  }

  public List<Map<String, Object>> list(String status) {
    return status == null || status.isBlank()
      ? db.queryForList("SELECT * FROM notifications ORDER BY id DESC LIMIT 100")
      : db.queryForList("SELECT * FROM notifications WHERE status=? ORDER BY id DESC LIMIT 100", status);
  }

  public void retry(long id) {
    if (
      db.update(
        "UPDATE notifications SET status='PENDING',attempts=0,next_attempt_at=UTC_TIMESTAMP(6),error=NULL WHERE id=? AND status='FAILED'",
        id
      ) == 0
    ) throw ApiException.conflict("Only failed notifications can be retried");
  }

  public Map<String, Object> preference(long id) {
    var found = db.queryForList("SELECT email_enabled FROM notification_preferences WHERE customer_id=?", id);
    return Map.of("emailEnabled", found.isEmpty() || Boolean.TRUE.equals(found.get(0).get("email_enabled")));
  }

  public void preference(long id, boolean value) {
    db.update(
      "INSERT INTO notification_preferences VALUES(?,?) ON DUPLICATE KEY UPDATE email_enabled=VALUES(email_enabled)",
      id,
      value
    );
  }

  @Scheduled(fixedDelayString = "${MAIL_POLL_MS:30000}")
  public void dispatch() {
    if (!enabled || (!live && testRecipient.isBlank())) return;
    db.update("UPDATE notifications SET status='FAILED',error='Delivery attempt expired; retry from notifications' WHERE status='SENDING' AND attempts>=5 AND next_attempt_at<=UTC_TIMESTAMP(6)");
    db.update("UPDATE notifications SET status='SKIPPED',error='Event predates email activation' WHERE status IN ('PENDING','RETRY','SENDING') AND created_at<?",sendAfter);
    var work = db.queryForList(
      "SELECT id FROM notifications WHERE (status='PENDING' OR status='RETRY' OR status='SENDING') AND attempts<5 AND next_attempt_at<=UTC_TIMESTAMP(6) ORDER BY id LIMIT 10"
    );
    for (var entry : work) {
      long id = ((Number) entry.get("id")).longValue();
      if (
        db.update(
          "UPDATE notifications SET status='SENDING',attempts=attempts+1,next_attempt_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 5 MINUTE) WHERE id=? AND status IN ('PENDING','RETRY','SENDING') AND next_attempt_at<=UTC_TIMESTAMP(6)",
          id
        ) == 0
      ) continue;
      var row = db.queryForMap("SELECT * FROM notifications WHERE id=?", id);
      try {
        if ("CART_ABANDONED".equals(row.get("type")) && db.queryForObject("SELECT COUNT(*) FROM customer_carts WHERE customer_id=? AND status='ABANDONED' AND converted_order_id IS NULL AND CONCAT('cart-reminder:',reminder_cycle)=?",Long.class,row.get("customer_id"),row.get("event_key"))==0) {
          db.update("UPDATE notifications SET status='SKIPPED',error='Cart restored, changed, or purchased' WHERE id=?",id);
          continue;
        }
        if (!((Boolean) preference(((Number) row.get("customer_id")).longValue()).get("emailEnabled"))) {
          db.update(
            "UPDATE notifications SET status='SKIPPED',error='Email preference disabled' WHERE id=?",
            id
          );
          continue;
        }
        String customerEmail = Objects.toString(row.get("recipient"),"");
        if(customerEmail.isBlank()) {
          customerEmail=users.user(((Number)row.get("customer_id")).longValue()).email();
          db.update("UPDATE notifications SET recipient=? WHERE id=?",customerEmail,id);
        }
        String recipient=live?customerEmail:testRecipient;
        if(!deliverable(recipient)) {
          db.update("UPDATE notifications SET status='SKIPPED',error='Demo or invalid email address' WHERE id=?",id);
          continue;
        }
        gmail.send(id, recipient, "NOVARA · " + subject(row.get("type").toString()), html(row));
        db.update(
          "UPDATE notifications SET status='SENT',sent_at=UTC_TIMESTAMP(6),error=NULL,delivered_to=? WHERE id=?",
          recipient,
          id
        );
      } catch (RuntimeException e) {
        int attempts = ((Number) row.get("attempts")).intValue();
        db.update(
          "UPDATE notifications SET status=?,error=?,next_attempt_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL ? SECOND) WHERE id=?",
          attempts >= 5 ? "FAILED" : "RETRY",
          e instanceof IllegalStateException ? e.getMessage() : "Notification delivery failed",
          Math.min(3600, 60 * (1 << attempts)),
          id
        );
      }
    }
  }

  private String html(Map<String, Object> n) {
    if(n.get("order_id")==null) {
      String path=Objects.toString(n.get("target_path"),"/account");
      if(!path.startsWith("/account/"))path="/account";
      return "<html><body style='font-family:Arial;color:#222448;max-width:620px;margin:auto;padding:32px'><h1>NOVARA</h1><h2>"+escape(subject(n.get("type").toString()))+"</h2><p>"+escape(n.get("note"))+"</p><p><a href='"+escape(storeUrl+path)+"'>"+("CART_ABANDONED".equals(n.get("type"))?"Restore your shopping bag":"View your support tickets")+"</a></p><p><a href='"+escape(storeUrl+"/account")+"'>Manage email preferences</a></p></body></html>";
    }
    var order = db.queryForMap("SELECT number,customer_name,total FROM orders WHERE id=?", n.get("order_id"));
    var items = db.queryForList(
      "SELECT product_name,quantity,unit_price FROM order_items WHERE order_id=?",
      n.get("order_id")
    );
    StringBuilder body = new StringBuilder(
      "<html><body style='font-family:Arial;color:#222448;max-width:620px;margin:auto;padding:32px'><h1>NOVARA</h1><h2>"
    )
      .append(escape(subject(n.get("type").toString())))
      .append("</h2><p>Hello ")
      .append(escape(order.get("customer_name")))
      .append(",</p><p>")
      .append(escape(n.get("note")))
      .append("</p><p>Order ")
      .append(escape(order.get("number")))
      .append("</p><table width='100%'>");
    for (var i : items)
      body
        .append("<tr><td>")
        .append(escape(i.get("product_name")))
        .append("</td><td>")
        .append(i.get("quantity"))
        .append(" × USD ")
        .append(i.get("unit_price"))
        .append("</td></tr>");
    return body
      .append("</table><p>Order total: USD ")
      .append(order.get("total"))
      .append("</p><p><a href='")
      .append(escape(storeUrl + "/account/orders/" + n.get("order_id")))
      .append("'>View order and receipt</a></p><p>")
      .append(escape(n.get("created_at")))
      .append(" UTC</p><small>New payments and refunds use PayPal Sandbox. No real money is transferred.</small></body></html>")
      .toString();
  }

  static boolean deliverable(String email) {
    if(email==null||!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))return false;
    String domain=email.substring(email.lastIndexOf('@')+1).toLowerCase(Locale.ROOT);
    return !domain.matches(".*\\.(demo|test|invalid|local|example)$")&&!Set.of("example.com","example.net","example.org").contains(domain);
  }

  static String subject(String type) {
    return switch(type) {
      case "ORDER_PENDING" -> "Thank you for your order";
      case "PAYMENT_PAID" -> "Payment received";
      case "PAYMENT_FAILED" -> "Your payment needs attention";
      case "PAYMENT_REFUNDED" -> "Your payment has been refunded";
      case "ORDER_SHIPPED", "SHIPMENT_IN_TRANSIT" -> "Your order is on its way";
      case "ORDER_DELIVERED", "SHIPMENT_DELIVERED" -> "Your order has been delivered";
      case "SHIPMENT_OUT_FOR_DELIVERY" -> "Your order is out for delivery";
      case "SHIPMENT_DELIVERY_FAILED" -> "An update about your delivery";
      case "CART_ABANDONED" -> "Your shopping bag is waiting for you";
      case "TICKET_CREATED" -> "We received your support request";
      case "TICKET_REPLY" -> "NOVARA support has replied";
      default -> type.replace('_',' ').toLowerCase(Locale.ROOT);
    };
  }

  private static String escape(Object value) {
    return HtmlUtils.htmlEscape(value == null ? "" : value.toString());
  }
}
