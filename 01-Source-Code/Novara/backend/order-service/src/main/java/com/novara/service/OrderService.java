package com.novara.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.*;
import com.novara.api.Views.*;
import com.novara.domain.Model.*;
import com.novara.domain.Repositories.*;
import com.novara.security.AuthService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService {

  private final Orders orders;
  private final com.novara.remote.UserDirectory users;
  private final Addresses addresses;
  private final Payments payments;
  private final PaymentEvents events;
  private final Shipments shipments;
  private final Histories histories;
  private final com.novara.remote.ProductClient catalog;
  private final org.springframework.context.ApplicationContext context;
  private final org.springframework.jdbc.core.JdbcTemplate db;
  private final Views views;
  private final ObjectMapper json;

  public OrderService(
    Orders o,
    com.novara.remote.UserDirectory u,
    Addresses a,
    Payments pay,
    PaymentEvents e,
    Shipments s,
    Histories h,
    com.novara.remote.ProductClient c,
    org.springframework.context.ApplicationContext context,
    org.springframework.jdbc.core.JdbcTemplate db,
    Views v,
    ObjectMapper j
  ) {
    orders = o;
    users = u;
    addresses = a;
    payments = pay;
    events = e;
    shipments = s;
    histories = h;
    catalog = c;
    this.context = context;
    this.db = db;
    views = v;
    json = j;
  }

  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public OrderView checkout(Long userId, Requests.Checkout r) {
    if (r.paymentMethod() != PaymentMethod.PAYPAL) throw ApiException.bad("Select PayPal to complete checkout");
    context.getBean(PayPalClient.class).requireConfigured();
    return context.getBean(CheckoutCoordinator.class).checkout(userId, r);
  }

  @Transactional
  public OrderView createReserved(
    Long userId,
    Requests.Checkout r,
    String hash,
    String reservationId,
    java.util.List<com.novara.common.InternalContracts.Quote> quotes
  ) {
    var existing = orders.findByCustomerIdAndIdempotencyKey(userId, r.idempotencyKey());
    if (existing.isPresent()) return views.order(existing.get());
    User customer = users.findById(userId).orElseThrow(ApiException::unauthorized);
    if (customer.role != Role.CUSTOMER) throw ApiException.denied();
    Order order = new Order();
    order.customer = customer;
    order.number =
      "NV-" +
      LocalDate.now(ZoneOffset.UTC).toString().replace("-", "") +
      "-" +
      UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    order.idempotencyKey = r.idempotencyKey();
    order.requestHash = hash;
    order.reservationId = reservationId;
    order.operationPending = true;
    order.subtotal = BigDecimal.ZERO;
    for (var q : quotes) {
      OrderItem i = new OrderItem();
      i.order = order;
      i.productId = q.productId();
      i.productName = q.name();
      i.sku = q.sku();
      i.image = q.image();
      i.quantity = q.quantity();
      i.unitPrice = q.unitPrice();
      order.items.add(i);
      order.subtotal = order.subtotal.add(i.unitPrice.multiply(BigDecimal.valueOf(i.quantity)));
    }
    order.shipping =
      order.subtotal.compareTo(new BigDecimal("100")) >= 0 ? new BigDecimal("0.00") : new BigDecimal("9.95");
    order.total = order.subtotal.add(order.shipping);
    context.getBean(PromotionService.class).apply(order,r.couponCode());
    if (order.total.signum() <= 0) throw ApiException.bad("PayPal requires a positive order total");
    order.address = saveAddress(customer, r.address());
    orders.save(order);
    Payment pay = new Payment();
    pay.order = order;
    pay.amount = order.total;
    pay.method = r.paymentMethod();
    pay.reference = "NV-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
    pay.status = PaymentStatus.PENDING;
    order.payment = payments.save(pay);
    db.update("INSERT INTO paypal_checkouts(order_id,create_key,capture_key,state) VALUES(?,?,?,'CREATING')",
      order.id, UUID.randomUUID().toString(), UUID.randomUUID().toString());
    history(order, customer, "Checkout recorded; reservation settlement pending");
    orders.flush();
    context.getBean(PromotionService.class).redeem(order);
    return views.order(order);
  }

  @Transactional
  public OrderView settleCheckout(Long id, Requests.Checkout r) {
    Order o = orders.lock(id).orElseThrow();
    if (!o.operationPending) return views.order(o);
    o.stockAllocated = true;
    o.payment.status = PaymentStatus.PENDING;
    o.operationPending = false;
    db.update("UPDATE checkout_operations SET state='COMPLETED',order_id=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?", o.id, o.reservationId);
    event(o.payment, "Awaiting PayPal approval and verified capture");
    return views.order(o);
  }

  private Address saveAddress(User user, Requests.AddressInput r) {
    Address a = new Address();
    a.userId = user.id;
    a.recipient = r.recipient();
    a.phone = r.phone();
    a.line1 = r.line1();
    a.line2 = r.line2();
    a.city = r.city();
    a.region = r.region();
    a.postalCode = r.postalCode();
    a.country = r.country();
    return addresses.save(a);
  }

  public OrderView get(Long id, Long userId, boolean admin) {
    Order o = orders.findById(id).orElseThrow(() -> ApiException.missing("Order"));
    if (!admin && !o.customer.id.equals(userId)) throw ApiException.missing("Order");
    return views.order(o);
  }

  public com.novara.common.PageEnvelope<OrderView> list(
    Long customer,
    String q,
    OrderStatus status,
    PaymentStatus payment,
    LocalDate from,
    LocalDate to,
    int page,
    int size,
    String sort
  ) {
    if (from != null && to != null && from.isAfter(to)) throw ApiException.bad(
      "Start date must not follow end date"
    );
    return PageView.of(
      orders
        .findAll(
          (root, query, cb) -> {
            var ps = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (customer != null) ps.add(cb.equal(root.get("customer").get("id"), customer));
            if (q != null && !q.isBlank()) ps.add(
              cb.or(
                cb.like(cb.lower(root.get("number")), Paging.like(q), '\\'),
                cb.like(cb.lower(root.get("customer").get("name")), Paging.like(q), '\\'),
                cb.like(cb.lower(root.get("customer").get("email")), Paging.like(q), '\\')
              )
            );
            if (status != null) ps.add(cb.equal(root.get("status"), status));
            if (payment != null) ps.add(cb.equal(root.get("payment").get("status"), payment));
            if (from != null) ps.add(
              cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay().toInstant(ZoneOffset.UTC))
            );
            if (to != null) ps.add(
              cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC))
            );
            return cb.and(ps.toArray(jakarta.persistence.criteria.Predicate[]::new));
          },
          Paging.page(page, size, sort, Set.of("createdAt", "total", "number", "status"))
        )
        .map(views::order)
    );
  }

  public static boolean canTransition(OrderStatus from, OrderStatus to) {
    return switch (from) {
      case PENDING -> to == OrderStatus.CONFIRMED;
      case CONFIRMED -> to == OrderStatus.PROCESSING;
      case PROCESSING -> to == OrderStatus.SHIPPED;
      case SHIPPED -> to == OrderStatus.DELIVERED;
      default -> false;
    };
  }

  @Transactional
  public OrderView transition(Long id, Requests.Transition r, Long actorId) {
    Order o = orders.lock(id).orElseThrow(() -> ApiException.missing("Order"));
    if (o.operationPending) throw ApiException.conflict("An order operation is pending recovery");
    User actor = users.findById(actorId).orElseThrow();
    if (!canTransition(o.status, r.status())) throw ApiException.conflict(
      "Cannot move an order from " + o.status + " to " + r.status()
    );
    if ((o.payment.method != PaymentMethod.COD && o.payment.status != PaymentStatus.PAID) || o.payment.status == PaymentStatus.FAILED || !o.stockAllocated) throw ApiException.conflict(
      "Successful payment or cash-on-delivery allocation is required"
    );
    if (r.status() == OrderStatus.SHIPPED && o.shipment == null) throw ApiException.conflict(
      "Create a shipment before dispatching this order"
    );
    o.status = r.status();
    if (o.status == OrderStatus.SHIPPED) o.shipment.status = ShipmentStatus.IN_TRANSIT;
    if (o.status == OrderStatus.DELIVERED) {
      o.shipment.status = ShipmentStatus.DELIVERED;
      if (o.payment.method == PaymentMethod.COD && o.payment.status == PaymentStatus.PENDING) {
        o.payment.status = PaymentStatus.PAID;
        event(o.payment, "Cash collection recorded by staff on delivery (legacy COD order)");
      }
    }
    history(o, actor, r.note());
    return views.order(o);
  }

  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public OrderView cancel(Long id, String reason, Long actorId, boolean customerRequest) {
    return context.getBean(OrderMutationCoordinator.class).cancel(id, reason, actorId, customerRequest);
  }

  @Transactional
  public OrderView finishCancel(Long id, String reason, Long actorId, String actorName, String mutationId) {
    Order o = orders.lock(id).orElseThrow();
    if (o.status == OrderStatus.CANCELLED) return views.order(o);
    if (o.payment.status != PaymentStatus.PAID && o.payment.status != PaymentStatus.REFUNDED)
      db.update("DELETE FROM promotion_redemptions WHERE order_id=?", id);
    o.stockAllocated = false;
    o.status = OrderStatus.CANCELLED;
    o.operationPending = false;
    if (o.payment.status == PaymentStatus.PAID) {
      o.payment.status = PaymentStatus.REFUNDED;
      event(o.payment, o.payment.method == PaymentMethod.PAYPAL ? "PayPal refund verified after cancellation" : "Historical demonstration payment reversed; no provider funds moved");
    } else event(o.payment, "Order cancelled; no funds collected");
    if (o.shipment != null) {
      shipments.delete(o.shipment);
      o.shipment = null;
    }
    User actor = new User();
    actor.id = actorId;
    actor.name = actorName;
    history(o, actor, reason);
    db.update("UPDATE order_mutations SET state='COMPLETED' WHERE id=?", mutationId);
    return views.order(o);
  }

  @Transactional
  public void recordPayPalCapture(Long id, String captureId) {
    Order o = orders.lock(id).orElseThrow();
    if (o.payment.status == PaymentStatus.PAID || o.payment.status == PaymentStatus.REFUNDED) return;
    if (o.status == OrderStatus.CANCELLED || !o.stockAllocated || o.payment.method != PaymentMethod.PAYPAL)
      throw ApiException.conflict("This order cannot accept a payment");
    o.payment.status = PaymentStatus.PAID;
    o.payment.reference = captureId;
    db.update("UPDATE paypal_checkouts SET state='COMPLETED',capture_id=? WHERE order_id=?", captureId, id);
    context.getBean(CartService.class).converted(o.customer.id,o.id);
    event(o.payment, "PayPal Sandbox capture verified");
  }

  @Transactional
  public void recordPayPalFailure(Long id) {
    Order o = orders.lock(id).orElseThrow();
    if (o.payment.status != PaymentStatus.PENDING) return;
    o.payment.status = PaymentStatus.FAILED;
    db.update("UPDATE paypal_checkouts SET state='DENIED' WHERE order_id=?", id);
    event(o.payment, "PayPal declined the payment; inventory release queued");
  }

  @Transactional
  public void recordPayPalRefund(Long id, String note) {
    Order o = orders.lock(id).orElseThrow();
    if (o.payment.status != PaymentStatus.PAID) return;
    o.payment.status = PaymentStatus.REFUNDED;
    event(o.payment, note);
  }

  @Transactional
  public ShipmentView createShipment(Requests.ShipmentInput r, Long actorId) {
    Order o = orders.lock(r.orderId()).orElseThrow(() -> ApiException.missing("Order"));
    if (o.operationPending) throw ApiException.conflict("An order operation is pending recovery");
    if (o.status != OrderStatus.PROCESSING) throw ApiException.conflict(
      "Shipments can only be created for processing orders"
    );
    if (o.shipment != null) throw ApiException.conflict("A shipment already exists for this order");
    Shipment s = new Shipment();
    s.order = o;
    s.carrier = r.carrier();
    s.estimatedDelivery = r.estimatedDelivery();
    s.trackingNumber =
      "NVX" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    o.shipment = shipments.save(s);
    history(o, users.findById(actorId).orElseThrow(), "Shipping label created: " + s.trackingNumber);
    return Views.shipment(s);
  }

  @Transactional
  public ShipmentView updateShipment(Long id, ShipmentStatus status, Long actorId) {
    Long orderId = shipments.orderId(id).orElseThrow(() -> ApiException.missing("Shipment"));
    if (status != ShipmentStatus.IN_TRANSIT && status != ShipmentStatus.DELIVERED) throw ApiException.conflict(
      "Use delivery tracking to record this shipment milestone"
    );
    transition(
      orderId,
      new Requests.Transition(
        status == ShipmentStatus.IN_TRANSIT ? OrderStatus.SHIPPED : OrderStatus.DELIVERED,
        "Shipment updated to " + status
      ),
      actorId
    );
    return Views.shipment(shipments.findById(id).orElseThrow());
  }

  public com.novara.common.PageEnvelope<ShipmentView> shipments(int page, int size) {
    return PageView.of(
      shipments.findAll(Paging.page(page, size, "createdAt,desc", Set.of("createdAt"))).map(Views::shipment)
    );
  }

  public com.novara.common.PageEnvelope<PaymentView> payments(PaymentStatus status, int page, int size) {
    return PageView.of(
      payments
        .findAll(
          (root, q, cb) -> status == null ? cb.conjunction() : cb.equal(root.get("status"), status),
          Paging.page(page, size, "createdAt,desc", Set.of("createdAt"))
        )
        .map(views::payment)
    );
  }

  public PaymentView payment(Long id) {
    return views.payment(payments.findById(id).orElseThrow(() -> ApiException.missing("Payment")));
  }

  private void history(Order o, User actor, String note) {
    History h = new History();
    h.order = o;
    h.actor = new Actor(actor);
    h.status = o.status;
    h.note = note;
    histories.saveAndFlush(h);
    db.update("INSERT INTO notifications(event_key,order_id,customer_id,recipient,type,note) VALUES(?,?,?,?,?,?)","order-history:"+h.id,o.id,o.customer.id,o.customer.email,"ORDER_"+h.status,note);
  }

  private void event(Payment p, String note) {
    PaymentEvent e = new PaymentEvent();
    e.payment = p;
    e.status = p.status;
    e.note = note;
    events.saveAndFlush(e);
    if(p.status==PaymentStatus.PAID)context.getBean(LoyaltyService.class).earn(p.order.customer.id,p.order.id,p.amount);
    if(p.status==PaymentStatus.REFUNDED)context.getBean(LoyaltyService.class).reverse(p.order.customer.id,p.order.id,-p.order.id,p.amount,p.amount);
    db.update("INSERT INTO notifications(event_key,order_id,customer_id,recipient,type,note) VALUES(?,?,?,?,?,?)","payment-event:"+e.id,p.order.id,p.order.customer.id,p.order.customer.email,"PAYMENT_"+e.status,note);
  }
}
