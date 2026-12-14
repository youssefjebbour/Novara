package com.novara.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class Model {

  public enum Role {
    ADMIN,
    MANAGER,
    STAFF,
    CUSTOMER,
  }

  public enum OrderStatus {
    PENDING,
    CONFIRMED,
    PROCESSING,
    SHIPPED,
    DELIVERED,
    CANCELLED,
  }

  public enum PaymentStatus {
    PENDING,
    PAID,
    FAILED,
    REFUNDED,
  }

  public enum PaymentMethod {
    CARD,
    COD,
  }

  public enum ShipmentStatus {
    CREATED,
    IN_TRANSIT,
    DELIVERED,
  }

  @MappedSuperclass
  public abstract static class Base {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public Instant createdAt = Instant.now();
  }

  @Entity
  @Table(name = "categories")
  public static class Category extends Base {

    @Column(nullable = false, unique = true, length = 80)
    public String name;

    @Column(nullable = false, unique = true, length = 80)
    public String slug;
  }

  @Entity(name = "Product")
  @Table(name = "products")
  public static class Product extends Base {

    @Column(nullable = false, unique = true, length = 80)
    public String sku;

    @Column(nullable = false, length = 160)
    public String name;

    @Column(nullable = false, length = 5000)
    public String description;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal price;

    @Column(precision = 12, scale = 2)
    public BigDecimal compareAtPrice;

    @ManyToOne(optional = false)
    public Category category;

    @Column(nullable = false)
    public boolean active = true;

    @Column(nullable = false)
    public boolean featured;

    @Column(nullable = false, length = 2000)
    public String specifications;

    @ElementCollection
    @CollectionTable(name = "product_images", joinColumns = @JoinColumn(name = "product_id"))
    @OrderColumn(name = "position")
    @Column(name = "url", length = 500)
    public List<String> images = new ArrayList<>();
  }

  @Entity(name = "Inventory")
  @Table(name = "inventory")
  public static class Inventory extends Base {

    @OneToOne(optional = false)
    @JoinColumn(unique = true)
    public Product product;

    @Column(nullable = false)
    public int quantity;

    @Column(nullable = false)
    public int lowStockThreshold = 10;

    @Version
    public long version;
  }

  @Entity
  @Table(name = "inventory_movements")
  public static class Movement extends Base {

    @ManyToOne(optional = false)
    public Product product;

    @Embedded
    public User actor;

    public Long orderId;

    @Column(nullable = false)
    public int delta;

    @Column(nullable = false)
    public int balanceAfter;

    @Column(nullable = false, length = 255)
    public String reason;
  }

  @Embeddable
  public static class User {

    @Column(name = "actor_id")
    public Long id;

    @Column(name = "actor_name", length = 100)
    public String name;

    @Column(name = "actor_email", length = 254)
    public String email;

    @Column(name = "actor_phone", length = 30)
    public String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", length = 20)
    public Role role;

    @Column(name = "actor_active")
    public boolean active;

    @Column(name = "actor_created_at")
    public Instant createdAt;
  }
}
