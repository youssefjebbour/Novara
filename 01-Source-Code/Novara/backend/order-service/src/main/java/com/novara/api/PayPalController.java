package com.novara.api;

import com.novara.security.AuthService.Identity;
import com.novara.service.PayPalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders/{orderId}/paypal")
@PreAuthorize("hasRole('CUSTOMER')")
public class PayPalController {
  private final PayPalService paypal;
  public PayPalController(PayPalService paypal) { this.paypal = paypal; }
  public record Approval(@NotBlank @Pattern(regexp="[A-Za-z0-9]{5,64}") String token) {}

  @PostMapping
  public PayPalService.Checkout create(@PathVariable long orderId, @AuthenticationPrincipal Identity identity) {
    return paypal.start(orderId, identity.userId());
  }
  @PostMapping("/capture")
  public Views.OrderView capture(@PathVariable long orderId, @AuthenticationPrincipal Identity identity,
      @Valid @RequestBody Approval approval) {
    return paypal.capture(orderId, identity.userId(), approval.token());
  }
  @GetMapping
  public Views.OrderView status(@PathVariable long orderId, @AuthenticationPrincipal Identity identity) {
    return paypal.status(orderId, identity.userId());
  }
}
