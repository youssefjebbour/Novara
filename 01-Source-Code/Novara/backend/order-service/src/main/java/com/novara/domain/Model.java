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
    PAYPAL,
    CARD,
    COD,
  }

  public enum ShipmentStatus {
    CREATED,
    LABEL_CREATED,
    PICKED_UP,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    DELIVERY_FAILED,
    RETURN_TO_SENDER,
    CANCELLED,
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
  @Table(name = "addresses")
  public static class Address extends Base {

    @Column(name = "user_id", nullable = false)
    public Long userId;

    @Column(nullable = false, length = 100)
    public String recipient;

    @Column(nullable = false, length = 30)
    public String phone;

    @Column(nullable = false)
    public String line1;

    @Column(length = 100)
    public String line2;

    @Column(nullable = false, length = 100)
    public String city;

    @Column(nullable = false, length = 100)
    public String region;

    @Column(nullable = false, length = 20)
    public String postalCode;

    @Column(nullable = false, length = 80)
    public String country;
  }

  @Entity(name = "CustomerOrder")
  @Table(
    name = "orders",
    uniqueConstraints = @UniqueConstraint(columnNames = { "customer_id", "idempotency_key" })
  )
  public static class Order extends Base {

    @Column(nullable = false, unique = true, length = 40)
    public String number;

    @Embedded
    public User customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public OrderStatus status = OrderStatus.PENDING;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal subtotal;
    @Column(nullable=false,precision=12,scale=2)
    public BigDecimal discount=BigDecimal.ZERO;
    @Column(length=40)
    public String couponCode;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal shipping;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal total;

    @Column(nullable = false)
    public boolean stockAllocated;

    public String reservationId;
    public boolean operationPending;

    @Column(nullable = false, length = 80)
    public String idempotencyKey;

    @Column(nullable = false, length = 64)
    public String requestHash;

    @ManyToOne(optional = false)
    public Address address;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    public List<OrderItem> items = new ArrayList<>();

    @OneToOne(mappedBy = "order", cascade = CascadeType.ALL)
    public Payment payment;

    @OneToOne(mappedBy = "order", cascade = CascadeType.ALL)
    public Shipment shipment;
  }

  @Entity
  @Table(name = "order_items")
  public static class OrderItem extends Base {

    @ManyToOne(optional = false)
    public Order order;

    @Column(nullable = false)
    public Long productId;

    @Column(length = 500)
    public String image;

    @Column(nullable = false, length = 160)
    public String productName;

    @Column(nullable = false, length = 80)
    public String sku;

    @Column(nullable = false)
    public int quantity;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal unitPrice;
    @Column(nullable=false,precision=12,scale=2)
    public BigDecimal discount=BigDecimal.ZERO;
  }

  @Entity
  @Table(name = "payments")
  public static class Payment extends Base {

    @OneToOne(optional = false)
    @JoinColumn(unique = true)
    public Order order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public PaymentStatus status;

    @Column(nullable = false, precision = 12, scale = 2)
    public BigDecimal amount;

    @Column(nullable = false, length = 50)
    public String reference;
  }

  @Entity
  @Table(name = "payment_events")
  public static class PaymentEvent extends Base {

    @ManyToOne(optional = false)
    public Payment payment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public PaymentStatus status;

    @Column(nullable = false, length = 255)
    public String note;
  }

  @Entity
  @Table(name = "shipments")
  public static class Shipment extends Base {

    @OneToOne(optional = false)
    @JoinColumn(unique = true)
    public Order order;

    @Column(nullable = false, unique = true, length = 50)
    public String trackingNumber;

    @Column(nullable = false, length = 80)
    public String carrier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public ShipmentStatus status = ShipmentStatus.CREATED;

    @Column(nullable = false)
    public LocalDate estimatedDelivery;
  }

  @Entity
  @Table(name = "order_status_history")
  public static class History extends Base {

    @ManyToOne(optional = false)
    public Order order;

    @Embedded
    public Actor actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public OrderStatus status;

    @Column(nullable = false, length = 255)
    public String note;
  }

  @Embeddable
  public static class User {

    @Column(name = "customer_id")
    public Long id;

    @Column(name = "customer_name", length = 100)
    public String name;

    @Column(name = "customer_email", length = 254)
    public String email;

    @Column(name = "customer_phone", length = 30)
    public String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_role", length = 20)
    public Role role;

    @Column(name = "customer_active")
    public boolean active;

    @Column(name = "customer_created_at")
    public Instant createdAt;
  }

  @Embeddable
  public static class Actor {

    @Column(name = "actor_id")
    public Long id;

    @Column(name = "actor_name", length = 100)
    public String name;

    public Actor() {}

    public Actor(User u) {
      id = u.id;
      name = u.name;
    }
  }
}
