package com.novara.api;

import com.novara.api.Views.*;
import com.novara.security.AuthService.Identity;
import com.novara.service.*;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class StoreController {

  private final OrderService orders;

  public StoreController(OrderService o) {
    orders = o;
  }

  @PostMapping("/orders")
  @PreAuthorize("hasRole('CUSTOMER')")
  @ResponseStatus(HttpStatus.CREATED)
  public OrderView checkout(@AuthenticationPrincipal Identity id, @Valid @RequestBody Requests.Checkout r) {
    return orders.checkout(id.userId(), r);
  }

  @GetMapping("/orders/my-orders")
  public com.novara.common.PageEnvelope<OrderView> myOrders(
    @AuthenticationPrincipal Identity id,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "10") int size
  ) {
    return orders.list(id.userId(), null, null, null, null, null, page, size, "createdAt,desc");
  }

  @GetMapping({ "/orders/{orderId}", "/orders/{orderId}/tracking" })
  public OrderView order(@PathVariable Long orderId, @AuthenticationPrincipal Identity id) {
    return orders.get(orderId, id.userId(), false);
  }

  @PostMapping("/orders/{orderId}/cancel")
  public OrderView cancel(
    @PathVariable Long orderId,
    @AuthenticationPrincipal Identity id,
    @Valid @RequestBody Requests.Cancel r
  ) {
    return orders.cancel(orderId, r.reason(), id.userId(), true);
  }

}
