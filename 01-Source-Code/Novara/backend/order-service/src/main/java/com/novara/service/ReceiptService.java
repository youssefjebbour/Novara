package com.novara.service;

import com.novara.api.ApiException;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReceiptService {

  private final JdbcTemplate db;

  public ReceiptService(JdbcTemplate db) {
    this.db = db;
  }

  public List<Map<String, Object>> list(long customerId) {
    return db.queryForList(
      "SELECT o.id orderId,o.number orderNumber,p.reference,p.amount,p.status,'PAYMENT' kind,p.id sourceId FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.customer_id=? AND p.status IN ('PAID','REFUNDED') UNION ALL SELECT o.id,o.number,r.reference,r.amount,r.status,'REFUND',r.application_id FROM refunds r JOIN return_applications a ON a.id=r.application_id JOIN orders o ON o.id=a.order_id WHERE o.customer_id=? AND r.status='COMPLETED' ORDER BY orderId DESC",
      customerId,
      customerId
    );
  }

  @Transactional
  public byte[] receipt(long orderId, long customerId) {
    var rows = db.queryForList(
      "SELECT o.*,p.id payment_id,p.status payment_status,p.method,p.amount,p.reference,(SELECT MIN(created_at) FROM payment_events WHERE payment_id=p.id AND status='PAID') paid_at FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.id=? AND o.customer_id=?",
      orderId,
      customerId
    );
    if (rows.isEmpty()) throw ApiException.missing("Payment receipt");
    var o = rows.getFirst();
    if (!Set.of("PAID", "REFUNDED").contains(o.get("payment_status"))) throw ApiException.conflict(
      "A receipt is available after payment succeeds"
    );
    String key = "payment:" + o.get("payment_id"),
      number = "NV-RCPT-" + o.get("payment_id");
    var existing = archived(key, customerId);
    if (existing != null) return existing;
    var lines = new ArrayList<String>();
    lines.add("Receipt: " + number);
    lines.add("Order: " + o.get("number"));
    lines.add("Customer: " + o.get("customer_name"));
    lines.add("Email: " + o.get("customer_email"));
    lines.add("Payment date (UTC): " + o.get("paid_at"));
    lines.add("Method: " + o.get("method"));
    lines.add("Transaction: " + o.get("reference"));
    lines.add("Original payment status: PAID");
    lines.add("");
    lines.add("PRODUCT / SKU / QUANTITY / UNIT PRICE / LINE TOTAL");
    for (var i : db.queryForList(
      "SELECT product_name,sku,quantity,unit_price,quantity*unit_price line_total FROM order_items WHERE order_id=? ORDER BY id",
      orderId
    )) {
      lines.add(i.get("product_name") + " / " + i.get("sku"));
      lines.add(i.get("quantity") + " x USD " + i.get("unit_price") + " = USD " + i.get("line_total"));
    }
    lines.add("");
    lines.add("Subtotal: USD " + o.get("subtotal"));
    lines.add("Discounts: USD "+o.get("discount"));
    lines.add("Shipping: USD " + o.get("shipping"));
    lines.add("Taxes: USD 0.00");
    lines.add("TOTAL PAID: USD " + o.get("amount"));
    lines.add("");
    lines.add("Payment record. PayPal transactions use Sandbox; no real money is transferred.");
    return archive(key, number, "PAYMENT", orderId, customerId, render("PAYMENT RECEIPT", lines));
  }

  @Transactional
  public byte[] refund(long applicationId, long customerId) {
    var rows = db.queryForList(
      "SELECT r.*,a.order_id,o.number,o.customer_name,o.customer_email,p.reference payment_reference FROM refunds r JOIN return_applications a ON a.id=r.application_id JOIN orders o ON o.id=a.order_id JOIN payments p ON p.id=r.payment_id WHERE a.id=? AND o.customer_id=? AND r.status='COMPLETED'",
      applicationId,
      customerId
    );
    if (rows.isEmpty()) throw ApiException.missing("Refund receipt");
    var r = rows.getFirst();
    String key = "refund:" + r.get("id"),
      number = "NV-RF-" + r.get("id");
    var existing = archived(key, customerId);
    if (existing != null) return existing;
    var lines = new ArrayList<String>();
    lines.add("Receipt: " + number);
    lines.add("Order: " + r.get("number"));
    lines.add("Customer: " + r.get("customer_name"));
    lines.add("Email: " + r.get("customer_email"));
    lines.add("Return application: " + applicationId);
    lines.add("Original transaction: " + r.get("payment_reference"));
    lines.add("Refund transaction: " + r.get("reference"));
    lines.add("Completed (UTC): " + r.get("completed_at"));
    lines.add("Refund status: COMPLETED");
    for (var i : db.queryForList(
      "SELECT product_name,sku,quantity,unit_price FROM return_items WHERE application_id=? ORDER BY id",
      applicationId
    ))
      lines.add(
        i.get("product_name") +
          " / " +
          i.get("sku") +
          " / " +
          i.get("quantity") +
          " x USD " +
          i.get("unit_price")
      );
    lines.add("TOTAL REFUNDED: USD " + r.get("amount"));
    lines.add("Refund linked to the original payment. PayPal transactions use Sandbox.");
    return archive(
      key,
      number,
      "REFUND",
      ((Number) r.get("order_id")).longValue(),
      customerId,
      render("REFUND CONFIRMATION", lines)
    );
  }

  private byte[] archived(String key, long customer) {
    return db
      .query(
        "SELECT pdf FROM receipt_archives WHERE receipt_key=? AND customer_id=?",
        (rs, n) -> rs.getBytes(1),
        key,
        customer
      )
      .stream()
      .findFirst()
      .orElse(null);
  }

  private byte[] archive(String key, String number, String kind, long order, long customer, byte[] pdf) {
    db.update(
      "INSERT INTO receipt_archives(receipt_key,number,kind,order_id,customer_id,pdf) VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE receipt_key=receipt_key",
      key,
      number,
      kind,
      order,
      customer,
      pdf
    );
    return archived(key, customer);
  }

  public static byte[] render(String title, List<String> lines) {
    try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
      var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
      var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
      var wrapped = new ArrayList<String>();
      for (String raw : lines) {
        String text = printable(raw, font);
        if (text.isEmpty()) wrapped.add("");
        while (!text.isEmpty()) {
          int end = Math.min(text.length(), 95);
          while (end > 1 && (font.getStringWidth(text.substring(0, end)) / 1000) * 10 > 490) end--;
          wrapped.add(text.substring(0, end));
          text = text.substring(end);
        }
      }
      for (int offset = 0; offset < Math.max(1, wrapped.size()); offset += 34) {
        var page = new PDPage();
        document.addPage(page);
        try (var content = new PDPageContentStream(document, page)) {
          write(content, bold, 20, 750, "NOVARA");
          write(content, bold, 13, 718, title);
          float y = 684;
          for (int i = offset; i < Math.min(offset + 34, wrapped.size()); i++) {
            write(content, font, 10, y, wrapped.get(i));
            y -= 18;
          }
          write(content, font, 9, 40, "NOVARA Smart Commerce | Page " + document.getNumberOfPages());
        }
      }
      document.save(output);
      return output.toByteArray();
    } catch (Exception e) {
      throw new IllegalStateException("Receipt generation failed", e);
    }
  }

  private static void write(
    PDPageContentStream c,
    PDFont f,
    float size,
    float y,
    String text
  ) throws Exception {
    c.beginText();
    c.setFont(f, size);
    c.newLineAtOffset(54, y);
    c.showText(text);
    c.endText();
  }

  private static String printable(String text, PDFont font) {
    StringBuilder out = new StringBuilder();
    for (int cp : text.codePoints().toArray()) {
      String value = new String(Character.toChars(cp));
      try {
        font.encode(value);
        out.append(value);
      } catch (Exception e) {
        out.append('?');
      }
    }
    return out.toString();
  }
}
