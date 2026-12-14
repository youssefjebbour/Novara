package com.novara.service;

import com.novara.api.*;
import com.novara.api.Views.OrderView;
import com.novara.common.InternalContracts.*;
import com.novara.domain.Model.*;
import com.novara.domain.Repositories.Orders;
import com.novara.remote.ProductClient;
import com.novara.security.AuthService;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class OrderMutationCoordinator {

  private final JdbcTemplate db;
  private final Orders repo;
  private final org.springframework.context.ApplicationContext context;
  private final OrderService orders;
  private final ProductClient products;
  private final TransactionTemplate tx;
  private final OperationLocks locks;
  private final com.novara.remote.UserDirectory users;

  public OrderMutationCoordinator(
    JdbcTemplate d,
    Orders r,
    OrderService o,
    ProductClient p,
    PlatformTransactionManager tm,
    OperationLocks l,
    com.novara.remote.UserDirectory users,
    org.springframework.context.ApplicationContext context
  ) {
    this.users = users;
    this.context = context;
    locks = l;
    db = d;
    repo = r;
    orders = o;
    products = p;
    tx = new TransactionTemplate(tm);
  }

  public OrderView cancel(Long id, String reason, Long actor, boolean customer) {
    String key = prepare(id, actor, "CANCEL", reason, customer);
    if (key == null) return orders.get(id, actor, !customer);
    return execute(key);
  }

  private String prepare(
    Long id,
    Long actor,
    String kind,
    String reason,
    boolean customer
  ) {
    String actorName = users.findById(actor).orElseThrow(ApiException::unauthorized).name;
    return tx.execute(status -> {
      Order o = repo.lock(id).orElseThrow(() -> ApiException.missing("Order"));
      if (customer && !o.customer.id.equals(actor)) throw ApiException.missing("Order");
      if (kind.equals("CANCEL") && o.status == OrderStatus.CANCELLED) return null;
      if (o.operationPending) {
        var active = db.queryForList(
          "SELECT id,kind,actor_id,simulation FROM order_mutations WHERE order_id=? AND state NOT IN ('COMPLETED','FAILED')",
          id
        );
        if (
          !active.isEmpty() &&
          active.getFirst().get("kind").equals(kind) &&
          ((Number) active.getFirst().get("actor_id")).longValue() == actor
        ) return (String) active.getFirst().get("id");
        throw ApiException.conflict("Another order operation is pending recovery");
      }
      if (kind.equals("CANCEL")) {
        if(db.queryForObject("SELECT COUNT(*) FROM return_applications WHERE order_id=? AND status<>'REJECTED'",Long.class,id)>0)
          throw ApiException.conflict("This order has a return application; complete the return workflow instead of cancelling");
        if (
          o.status == OrderStatus.SHIPPED ||
          o.status == OrderStatus.DELIVERED ||
          (customer && o.status == OrderStatus.PROCESSING)
        ) throw ApiException.conflict("This order can no longer be cancelled");
      }
      String key = UUID.randomUUID().toString();
      String reservation = kind.equals("CANCEL") ? o.reservationId : key;
      db.update(
        "INSERT INTO order_mutations(id,order_id,actor_id,actor_name,kind,reason,simulation,reservation_id,state,created_at) VALUES (?,?,?,?,?,?,?,?,'NEW',UTC_TIMESTAMP(6))",
        key,
        id,
        actor,
        actorName,
        kind,
        reason,
        null,
        reservation
      );
      o.operationPending = true;
      return key;
    });
  }

  public OrderView execute(String id) {
    Long orderId = db.queryForObject("SELECT order_id FROM order_mutations WHERE id=?", Long.class, id);
    try (var paymentGuard = locks.acquire("payment-order:" + orderId); var guard = locks.acquire("mutation:" + id)) {
      return executeLocked(id);
    }
  }

  private OrderView executeLocked(String id) {
    String owner = UUID.randomUUID().toString();
    if (
      db.update(
        "UPDATE order_mutations SET lease_owner=?,lease_until=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 60 SECOND) WHERE id=? AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(6))",
        owner,
        id
      ) == 0
    ) throw ApiException.conflict("Operation in progress");
    try {
      var m = db.queryForMap("SELECT * FROM order_mutations WHERE id=?", id);
      Long orderId = ((Number) m.get("order_id")).longValue(),
        actor = ((Number) m.get("actor_id")).longValue();
      String reservation = (String) m.get("reservation_id");
      if (m.get("state").equals("COMPLETED")) return orders.get(orderId, actor, true);
      if (m.get("state").equals("FAILED")) throw ApiException.conflict(
        "Payment retry could not reserve inventory"
      );
      if (m.get("state").equals("COMPENSATING")) {
        products.release(reservation);
        fail(id, orderId);
        throw ApiException.conflict("Payment retry could not reserve inventory");
      }
      OrderView result;
      if (m.get("kind").equals("CANCEL")) {
        context.getBean(PayPalService.class).beforeCancel(orderId);
        if (reservation != null) products.release(reservation);
        result = orders.finishCancel(
          orderId,
          (String) m.get("reason"),
          actor,
          (String) m.get("actor_name"),
          id
        );
      } else {
        throw ApiException.conflict("Obsolete payment retry requires administrator review");
      }
      db.update("UPDATE order_mutations SET state='COMPLETED' WHERE id=?", id);
      return result;
    } finally {
      db.update(
        "UPDATE order_mutations SET lease_owner=NULL,lease_until=NULL WHERE id=? AND lease_owner=?",
        id,
        owner
      );
    }
  }

  private void fail(String id, Long orderId) {
    tx.executeWithoutResult(s -> {
      repo.lock(orderId).orElseThrow().operationPending = false;
      db.update("UPDATE order_mutations SET state='FAILED' WHERE id=?", id);
    });
  }

  @Scheduled(fixedDelayString = "${app.recovery-delay-ms:5000}")
  public void recover() {
    for (String id : db.queryForList(
      "SELECT id FROM order_mutations WHERE state NOT IN ('COMPLETED','FAILED') AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(6)) LIMIT 20",
      String.class
    ))
      try {
        execute(id);
      } catch (Exception e) {
        org.slf4j.LoggerFactory.getLogger(getClass()).warn(
          "MUTATION_RECOVERY_PENDING {} {}",
          id,
          e.getClass().getSimpleName()
        );
      }
  }
}
