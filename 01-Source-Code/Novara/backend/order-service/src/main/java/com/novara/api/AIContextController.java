package com.novara.api;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/internal/orders/ai")
public class AIContextController{
 private final JdbcTemplate db;
 public AIContextController(JdbcTemplate db){this.db=db;}
 @GetMapping("/customer/{id}") public Map<String,Object> customer(@PathVariable long id){return Map.of("orders",db.queryForList("SELECT o.id,o.number,o.status,o.total,p.status paymentStatus,s.tracking_number trackingNumber,s.carrier,s.status shipmentStatus FROM orders o JOIN payments p ON p.order_id=o.id LEFT JOIN shipments s ON s.order_id=o.id WHERE o.customer_id=? ORDER BY o.created_at DESC LIMIT 20",id),"returns",db.queryForList("SELECT id,order_id,status,refund_amount,decision_note FROM return_applications WHERE customer_id=? ORDER BY id DESC LIMIT 20",id),"purchasedProducts",db.queryForList("SELECT i.product_id,SUM(i.quantity) units FROM order_items i JOIN orders o ON o.id=i.order_id WHERE o.customer_id=? AND o.status<>'CANCELLED' GROUP BY i.product_id ORDER BY units DESC LIMIT 20",id));}
 @GetMapping("/demand/{id}") public Map<String,Object> demand(@PathVariable long id){return Map.of("periodDays",90,"dailyUnits",db.queryForList("SELECT DATE(o.created_at) day,SUM(i.quantity) units FROM order_items i JOIN orders o ON o.id=i.order_id JOIN payments p ON p.order_id=o.id WHERE i.product_id=? AND o.created_at>=DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 90 DAY) AND o.status<>'CANCELLED' AND p.status IN ('PAID','REFUNDED') GROUP BY DATE(o.created_at) ORDER BY day",id));}
}
