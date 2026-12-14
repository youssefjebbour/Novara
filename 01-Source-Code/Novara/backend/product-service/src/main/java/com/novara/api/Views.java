package com.novara.api;

import com.novara.domain.Model.*;
import com.novara.domain.Repositories.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

@Component
public class Views {

  private final Inventories inventory;

  public Views(Inventories i) {
    inventory = i;
  }

  public static final class PageView {

    private PageView() {}

    public static <T> com.novara.common.PageEnvelope<T> of(Page<T> p) {
      return new com.novara.common.PageEnvelope<>(
        p.getContent(),
        p.getNumber(),
        p.getSize(),
        p.getTotalElements(),
        p.getTotalPages()
      );
    }
  }

  public record UserView(
    Long id,
    String name,
    String email,
    String phone,
    Role role,
    boolean active,
    Instant createdAt
  ) {}

  public record CategoryView(Long id, String name, String slug) {}

  public record ProductView(
    Long id,
    String sku,
    String name,
    String description,
    BigDecimal price,
    BigDecimal compareAtPrice,
    CategoryView category,
    boolean active,
    boolean featured,
    String specifications,
    List<String> images,
    int stock,
    int lowStockThreshold,
    Instant createdAt
  ) {}

  public record AddressView(
    Long id,
    String recipient,
    String phone,
    String line1,
    String line2,
    String city,
    String region,
    String postalCode,
    String country
  ) {}

  public record ItemView(
    Long productId,
    String name,
    String sku,
    String image,
    int quantity,
    BigDecimal unitPrice,
    BigDecimal total
  ) {}

  public record PaymentEventView(PaymentStatus status, String note, Instant createdAt) {}

  public record PaymentView(
    Long id,
    Long orderId,
    String orderNumber,
    PaymentMethod method,
    PaymentStatus status,
    BigDecimal amount,
    String reference,
    Instant createdAt,
    List<PaymentEventView> history
  ) {}

  public record ShipmentView(
    Long id,
    Long orderId,
    String orderNumber,
    String trackingNumber,
    String carrier,
    ShipmentStatus status,
    LocalDate estimatedDelivery,
    AddressView address
  ) {}

  public record HistoryView(OrderStatus status, String note, String actor, Instant createdAt) {}

  public record OrderView(
    Long id,
    String number,
    UserView customer,
    OrderStatus status,
    BigDecimal subtotal,
    BigDecimal shipping,
    BigDecimal total,
    AddressView address,
    List<ItemView> items,
    PaymentView payment,
    ShipmentView shipment,
    List<HistoryView> history,
    Instant createdAt
  ) {}

  public record MovementView(
    Long id,
    Long productId,
    String productName,
    String sku,
    int delta,
    int balanceAfter,
    String reason,
    String actor,
    Long orderId,
    Instant createdAt
  ) {}

  public static CategoryView category(Category c) {
    return new CategoryView(c.id, c.name, c.slug);
  }

  public ProductView product(Product p) {
    var i = inventory.findByProductId(p.id).orElseThrow();
    return new ProductView(
      p.id,
      p.sku,
      p.name,
      p.description,
      p.price,
      p.compareAtPrice,
      category(p.category),
      p.active,
      p.featured,
      p.specifications,
      List.copyOf(p.images),
      i.quantity,
      i.lowStockThreshold,
      p.createdAt
    );
  }

  public static MovementView movement(Movement m) {
    return new MovementView(
      m.id,
      m.product.id,
      m.product.name,
      m.product.sku,
      m.delta,
      m.balanceAfter,
      m.reason,
      m.actor == null ? "System" : m.actor.name,
      m.orderId,
      m.createdAt
    );
  }
}
