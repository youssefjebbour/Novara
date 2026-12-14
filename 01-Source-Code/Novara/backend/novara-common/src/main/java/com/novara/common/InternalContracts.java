package com.novara.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class InternalContracts {

  private InternalContracts() {}

  public record UserInfo(
    Long id,
    String name,
    String email,
    String phone,
    String role,
    boolean active,
    Instant createdAt
  ) {}

  public record Identity(Long userId, Long sessionId, String role) {}

  public record Line(@NotNull @Positive Long productId, @Min(1) @Max(99) int quantity) {}

  public record Reserve(
    @NotBlank String requestHash,
    @NotEmpty List<@Valid Line> items,
    Long actorId,
    String actorName
  ) {}

  public record Quote(
    Long productId,
    String name,
    String sku,
    String image,
    BigDecimal unitPrice,
    int quantity
  ) {}

  public record Reservation(String id, String state, String requestHash, List<Quote> items) {}
  public record StockReceipt(@NotEmpty @Size(max=50) List<@Valid Line> items,@NotNull @Positive Long actorId,@NotBlank @Size(max=100) String actorName,@NotNull @Positive Long orderId) {}
}
