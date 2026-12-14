package com.novara.api;

import com.novara.security.AuthService.Identity;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders/checkout-status")
public class CheckoutStatusController {

  private final JdbcTemplate db;

  public CheckoutStatusController(JdbcTemplate db) {
    this.db = db;
  }

  @GetMapping("/{key}")
  public Map<String, Object> status(@PathVariable String key, @AuthenticationPrincipal Identity identity) {
    var rows = db.queryForList(
      "SELECT state,order_id orderId,error_message message FROM checkout_operations WHERE customer_id=? AND idempotency_key=?",
      identity.userId(),
      key
    );
    if (rows.isEmpty()) throw ApiException.missing("Checkout");
    return rows.getFirst();
  }
}
