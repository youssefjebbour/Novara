package com.novara.api;

import com.novara.api.Views.*;
import com.novara.domain.Model.*;
import com.novara.security.AuthService.Identity;
import com.novara.service.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

  private final OrderService orders;

  public AdminController(OrderService o) {
    orders = o;
  }

  @GetMapping("/orders")
  public com.novara.common.PageEnvelope<OrderView> orders(
    @RequestParam(required = false) String q,
    @RequestParam(required = false) OrderStatus status,
    @RequestParam(required = false) PaymentStatus paymentStatus,
    @RequestParam(required = false) LocalDate from,
    @RequestParam(required = false) LocalDate to,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "10") int size,
    @RequestParam(defaultValue = "createdAt,desc") String sort
  ) {
    return orders.list(null, q, status, paymentStatus, from, to, page, size, sort);
  }

  @GetMapping("/orders/{id}")
  public OrderView order(@PathVariable Long id) {
    return orders.get(id, null, true);
  }

  @PatchMapping("/orders/{id}/status")
  public OrderView status(
    @PathVariable Long id,
    @Valid @RequestBody Requests.Transition r,
    @AuthenticationPrincipal Identity actor
  ) {
    return orders.transition(id, r, actor.userId());
  }

  @PostMapping("/orders/{id}/cancel")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public OrderView cancel(
    @PathVariable Long id,
    @Valid @RequestBody Requests.Cancel r,
    @AuthenticationPrincipal Identity actor
  ) {
    return orders.cancel(id, r.reason(), actor.userId(), false);
  }

  @GetMapping("/payments")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public com.novara.common.PageEnvelope<PaymentView> payments(
    @RequestParam(required = false) PaymentStatus status,
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "15") int size
  ) {
    return orders.payments(status, page, size);
  }

  @GetMapping("/payments/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public PaymentView payment(@PathVariable Long id) {
    return orders.payment(id);
  }

  @GetMapping("/shipments")
  public com.novara.common.PageEnvelope<ShipmentView> shipments(
    @RequestParam(defaultValue = "0") int page,
    @RequestParam(defaultValue = "15") int size
  ) {
    return orders.shipments(page, size);
  }

  @PostMapping("/shipments")
  @ResponseStatus(HttpStatus.CREATED)
  public ShipmentView shipment(
    @Valid @RequestBody Requests.ShipmentInput r,
    @AuthenticationPrincipal Identity actor
  ) {
    return orders.createShipment(r, actor.userId());
  }

  @PatchMapping("/shipments/{id}/status")
  public ShipmentView shipmentStatus(
    @PathVariable Long id,
    @Valid @RequestBody Requests.ShipmentUpdate r,
    @AuthenticationPrincipal Identity actor
  ) {
    return orders.updateShipment(id, r.status(), actor.userId());
  }
}
