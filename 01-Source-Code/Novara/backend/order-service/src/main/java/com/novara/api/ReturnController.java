package com.novara.api;

import com.novara.security.AuthService.Identity;
import com.novara.service.ReturnService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class ReturnController {

  private final ReturnService returns;
  private final com.novara.service.ReturnReceiving receiving;

  public ReturnController(ReturnService returns,com.novara.service.ReturnReceiving receiving) {
    this.returns = returns;
    this.receiving=receiving;
  }

  public record Item(@NotNull @Positive Long orderItemId, @Min(1) @Max(99) int quantity) {}

  public record Submit(
    @NotBlank @Size(max = 80) String reason,
    @Size(max = 1000) String explanation,
    @NotEmpty @Size(max = 50) List<@Valid Item> items
  ) {}

  public record Decision(
    @NotBlank @Pattern(regexp = "APPROVED|REJECTED|UNDER_REVIEW") String status,
    @NotBlank @Size(max = 1000) String note
  ) {}

  public record Receipt(@NotBlank @Size(max=1000) String note){}
  @PostMapping("/api/admin/returns/{id}/receive")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public void receive(@PathVariable long id,@AuthenticationPrincipal Identity actor,@Valid @RequestBody Receipt receipt){receiving.accept(id,actor.userId(),receipt.note());}

  @PostMapping("/api/orders/{orderId}/returns")
  @ResponseStatus(HttpStatus.CREATED)
  public ReturnService.Application submit(
    @PathVariable long orderId,
    @AuthenticationPrincipal Identity id,
    @Valid @RequestBody Submit r
  ) {
    return returns.submit(
      id.userId(),
      orderId,
      new ReturnService.ApplicationRequest(
        r.reason(),
        r.explanation(),
        r
          .items()
          .stream()
          .map(i -> new ReturnService.ItemRequest(i.orderItemId(), i.quantity()))
          .toList()
      )
    );
  }

  @GetMapping("/api/returns/my")
  public List<ReturnService.Application> mine(@AuthenticationPrincipal Identity id) {
    return returns.customer(id.userId());
  }

  @GetMapping("/api/admin/returns")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public List<ReturnService.Application> all(@RequestParam(required = false) String status) {
    return returns.all(status);
  }

  @PostMapping("/api/admin/returns/{id}/decision")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public ReturnService.Application decide(
    @PathVariable long id,
    @AuthenticationPrincipal Identity actor,
    @Valid @RequestBody Decision r
  ) {
    return returns.decide(id, actor.userId(), r.status(), r.note());
  }

  @PostMapping("/api/admin/returns/{id}/refund")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  public ReturnService.Application refund(
    @PathVariable long id,
    @AuthenticationPrincipal Identity actor
  ) {
    return returns.refund(id, actor.userId());
  }
}
