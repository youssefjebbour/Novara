package com.novara.api;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Read-only projections of Order-owned records. Reporting composition belongs to Analytics. */
@RestController
@RequestMapping("/internal/orders")
@Transactional(readOnly = true)
public class ReportingController {

  private final JdbcTemplate db;

  public ReportingController(JdbcTemplate db) {
    this.db = db;
  }

  @GetMapping("/report")
  public Map<String, Object> report(@RequestParam int days) {
    if (days < 1 || days > 365) throw ApiException.bad("Days must be between 1 and 365");
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    var start = Date.valueOf(today.minusDays(days - 1));
    var result = new LinkedHashMap<String, Object>();
    result.put("from", start.toString());
    result.put("to", today.toString());
    result.put(
      "revenue",
      db.queryForObject(
        "SELECT COALESCE(SUM(p.amount),0) FROM payments p JOIN orders o ON o.id=p.order_id WHERE p.status='PAID' AND o.created_at>=?",
        BigDecimal.class,
        start
      )
    );
    result.put(
      "totalOrders",
      db.queryForObject("SELECT COUNT(*) FROM orders WHERE created_at>=?", Long.class, start)
    );
    result.put(
      "pendingOrders",
      db.queryForObject("SELECT COUNT(*) FROM orders WHERE status='PENDING'", Long.class)
    );
    result.put(
      "completedOrders",
      db.queryForObject(
        "SELECT COUNT(*) FROM orders WHERE status='DELIVERED' AND created_at>=?",
        Long.class,
        start
      )
    );
    var daily = db.queryForList(
      "SELECT DATE(o.created_at) day, COUNT(*) orders, SUM(CASE WHEN p.status='PAID' THEN o.total ELSE 0 END) revenue FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.created_at>=? GROUP BY DATE(o.created_at)",
      start
    );
    daily.forEach(row -> row.put("day", row.get("day").toString()));
    result.put("daily", daily);
    result.put(
      "statuses",
      db.queryForList(
        "SELECT status,COUNT(*) count FROM orders WHERE created_at>=? GROUP BY status ORDER BY count DESC",
        start
      )
    );
    return result;
  }

  @GetMapping("/rankings")
  public List<Map<String, Object>> rankings(@RequestParam int days, @RequestParam int limit) {
    if (days < 0 || days > 365 || limit < 1 || limit > 100) throw ApiException.bad("Invalid ranking range");
    // Zero denotes the all-time storefront ranking; dashboard periods remain 1–365 days.
    String sql =
      "SELECT i.product_id id,SUM(i.quantity) units,SUM(i.quantity*i.unit_price) revenue FROM order_items i JOIN orders o ON o.id=i.order_id JOIN payments p ON p.order_id=o.id WHERE o.status<>'CANCELLED' AND p.status<>'FAILED' AND o.operation_pending=0";
    var args = new ArrayList<Object>();
    if (days > 0) {
      sql += " AND o.created_at>=?";
      args.add(Date.valueOf(LocalDate.now(ZoneOffset.UTC).minusDays(days - 1)));
    }
    sql += " GROUP BY i.product_id ORDER BY units DESC,i.product_id LIMIT ?";
    args.add(limit);
    return db.queryForList(sql, args.toArray());
  }

  @GetMapping("/context")
  public Map<String, Object> context() {
    return Map.of(
      "allTimeOrderCount",
      db.queryForObject("SELECT COUNT(*) FROM orders", Long.class),
      "allTimeStatusDistribution",
      db.queryForList("SELECT status,COUNT(*) count FROM orders GROUP BY status ORDER BY status"),
      "recentOrders",
      db.queryForList(
        "SELECT number,status,total,created_at FROM orders ORDER BY created_at DESC,id DESC LIMIT 8"
      )
    );
  }
  @GetMapping("/business")
  public Map<String,Object> business(@RequestParam int days){
    if(days<1||days>365)throw ApiException.bad("Invalid reporting period");
    var start=Date.valueOf(LocalDate.now(ZoneOffset.UTC).minusDays(days-1));
    var result=new LinkedHashMap<String,Object>();
    result.put("summary",db.queryForMap("SELECT COUNT(*) totalOrders,COALESCE(SUM(CASE WHEN p.status IN ('PAID','REFUNDED') THEN p.amount ELSE 0 END),0) grossSales,COALESCE(SUM(CASE WHEN p.status='REFUNDED' THEN p.amount ELSE COALESCE(r.amount,0) END),0) refunds,COALESCE(SUM(CASE WHEN p.status='PAID' AND o.status<>'CANCELLED' THEN p.amount-COALESCE(r.amount,0) ELSE 0 END),0) netRevenue,COALESCE(AVG(CASE WHEN p.status IN ('PAID','REFUNDED') THEN p.amount END),0) averageOrderValue,COALESCE(SUM(o.status='CANCELLED')*100/NULLIF(COUNT(*),0),0) cancellationRate FROM orders o JOIN payments p ON p.order_id=o.id LEFT JOIN (SELECT payment_id,SUM(amount) amount FROM refunds WHERE status='COMPLETED' GROUP BY payment_id) r ON r.payment_id=p.id WHERE o.created_at>=?",start));
    result.put("daily",db.queryForList("SELECT DATE(o.created_at) day,COUNT(*) orders,COALESCE(SUM(CASE WHEN p.status='PAID' AND o.status<>'CANCELLED' THEN p.amount-COALESCE(r.amount,0) ELSE 0 END),0) revenue FROM orders o JOIN payments p ON p.order_id=o.id LEFT JOIN (SELECT payment_id,SUM(amount) amount FROM refunds WHERE status='COMPLETED' GROUP BY payment_id) r ON r.payment_id=p.id WHERE o.created_at>=? GROUP BY DATE(o.created_at) ORDER BY day",start));
    result.put("products",db.queryForList("SELECT i.product_id,i.product_name,i.sku,SUM(i.quantity) units,SUM(i.quantity*i.unit_price-i.discount) sales FROM order_items i JOIN orders o ON o.id=i.order_id JOIN payments p ON p.order_id=o.id WHERE o.created_at>=? AND o.status<>'CANCELLED' AND p.status IN ('PAID','REFUNDED') GROUP BY i.product_id,i.product_name,i.sku ORDER BY units DESC LIMIT 20",start));
    result.put("coupons",db.queryForList("SELECT p.code,COUNT(r.id) redemptions,COALESCE(SUM(r.discount),0) discount FROM promotions p LEFT JOIN promotion_redemptions r ON r.promotion_id=p.id AND r.created_at>=? GROUP BY p.id,p.code ORDER BY redemptions DESC",start));
    result.put("shipments",db.queryForList("SELECT status,COUNT(*) count FROM shipments GROUP BY status"));
    result.put("repeatPurchase",db.queryForMap("SELECT COUNT(*) purchasingCustomers,COALESCE(SUM(purchases>1),0) repeatCustomers FROM (SELECT customer_id,COUNT(*) purchases FROM orders WHERE created_at>=? AND status<>'CANCELLED' GROUP BY customer_id) buyers",start));
    result.put("days",days);return result;
  }
}
