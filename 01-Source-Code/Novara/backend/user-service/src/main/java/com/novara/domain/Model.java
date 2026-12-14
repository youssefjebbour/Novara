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

  @Entity(name = "AppUser")
  @Table(name = "users")
  public static class User extends Base {

    @Column(nullable = false, unique = true, length = 254)
    public String email;

    @Column(nullable = false)
    public String passwordHash;

    @Column(nullable = false, length = 100)
    public String name;

    @Column(length = 30)
    public String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Role role;

    @Column(nullable = false)
    public boolean active = true;
  }

  @Entity(name = "AuthSession")
  @Table(name = "auth_sessions")
  public static class Session extends Base {

    @ManyToOne(optional = false)
    public User user;

    @Column(nullable = false, unique = true, length = 64)
    public String refreshHash;

    @Column(nullable = false)
    public Instant expiresAt;

    @Column(nullable = false)
    public boolean revoked;
  }

  @Entity
  @Table(name = "newsletter_subscriptions")
  public static class Subscription extends Base {

    @Column(nullable = false, unique = true, length = 254)
    public String email;
  }
}
