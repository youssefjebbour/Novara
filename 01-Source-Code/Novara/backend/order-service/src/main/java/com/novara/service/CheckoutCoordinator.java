package com.novara.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.*;
import com.novara.api.Views.OrderView;
import com.novara.common.InternalContracts.*;
import com.novara.remote.*;
import com.novara.security.AuthService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class CheckoutCoordinator {

  private final JdbcTemplate db;
  private final UserDirectory users;
  private final ProductClient products;
  private final OrderService orders;
  private final ObjectMapper json;
  private final OperationLocks locks;

  public CheckoutCoordinator(
    JdbcTemplate d,
    UserDirectory u,
    ProductClient p,
    OrderService o,
    ObjectMapper j,
    OperationLocks l
  ) {
    locks = l;
    db = d;
    users = u;
    products = p;
    orders = o;
    json = j;
  }

  public OrderView checkout(Long customer, Requests.Checkout r) {
    String payload = encode(r),
      hash = AuthService.hash(payload),
      id = UUID.randomUUID().toString();
    db.update(
      "INSERT INTO checkout_operations(id,customer_id,idempotency_key,request_hash,request_json,state,created_at,updated_at) VALUES (?,?,?,?,?,'NEW',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE id=id",
      id,
      customer,
      r.idempotencyKey(),
      hash,
      payload
    );
    var op = db.queryForMap(
      "SELECT * FROM checkout_operations WHERE customer_id=? AND idempotency_key=?",
      customer,
      r.idempotencyKey()
    );
    if (!op.get("request_hash").equals(hash)) throw ApiException.conflict(
      "This checkout key was already used for a different request"
    );
    return execute((String) op.get("id"));
  }

  String encode(Object v) {
    try {
      return json.writeValueAsString(v);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private Requests.Checkout decode(Object s) {
    try {
      return json.readValue((String) s, Requests.Checkout.class);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private void state(String id, String state) {
    db.update("UPDATE checkout_operations SET state=?,updated_at=UTC_TIMESTAMP(6) WHERE id=?", state, id);
  }

  public OrderView execute(String id) {
    try (var guard = locks.acquire("checkout:" + id)) {
      return executeLocked(id);
    }
  }

  private OrderView executeLocked(String id) {
    String owner = UUID.randomUUID().toString();
    if (
      db.update(
        "UPDATE checkout_operations SET lease_owner=?,lease_until=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 60 SECOND) WHERE id=? AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(6))",
        owner,
        id
      ) == 0
    ) throw ApiException.conflict("Checkout is already in progress. Retry the same key.");
    try {
      var op = db.queryForMap("SELECT * FROM checkout_operations WHERE id=?", id);
      Long customer = ((Number) op.get("customer_id")).longValue();
      Requests.Checkout r = decode(op.get("request_json"));
      if (op.get("state").equals("COMPLETED")) return orders.get(
        ((Number) op.get("order_id")).longValue(),
        customer,
        false
      );
      if (op.get("state").equals("FAILED")) throw new ApiException(
        HttpStatus.valueOf(((Number) op.get("error_status")).intValue()),
        (String) op.get("error_message")
      );
      if (op.get("state").equals("COMPENSATING")) {
        products.release(id);
        state(id, "FAILED");
        throw new ApiException(
          HttpStatus.valueOf(((Number) op.get("error_status")).intValue()),
          (String) op.get("error_message")
        );
      }
      Long orderId = op.get("order_id") == null ? null : ((Number) op.get("order_id")).longValue();
      if (orderId == null) {
        var recorded = db.queryForList(
          "SELECT id FROM orders WHERE customer_id=? AND idempotency_key=? AND request_hash=?",
          Long.class,
          customer,
          r.idempotencyKey(),
          op.get("request_hash")
        );
        if (!recorded.isEmpty()) {
          orderId = recorded.getFirst();
          db.update(
            "UPDATE checkout_operations SET order_id=?,state='ORDER_CREATED' WHERE id=?",
            orderId,
            id
          );
        }
      }
      if (orderId == null) {
        try {
          var user = users.findById(customer).orElseThrow(ApiException::unauthorized);
          if (user.role != com.novara.domain.Model.Role.CUSTOMER) throw ApiException.denied();
          var lines = r
            .items()
            .stream()
            .map(i -> new Line(i.productId(), i.quantity()))
            .toList();
          var reservation = products.reserve(
            id,
            new Reserve((String) op.get("request_hash"), lines, customer, user.name)
          );
          state(id, "RESERVED");
          var order = orders.createReserved(
            customer,
            r,
            (String) op.get("request_hash"),
            id,
            reservation.items()
          );
          orderId = order.id();
          db.update(
            "UPDATE checkout_operations SET order_id=?,state='ORDER_CREATED',updated_at=UTC_TIMESTAMP(6) WHERE id=?",
            orderId,
            id
          );
        } catch (RuntimeException e) {
          int code =
            e instanceof ApiException a
              ? a.status.value()
              : e instanceof feign.FeignException f
                ? f.status()
                : 500;
          if (code >= 400 && code < 500) {
            db.update(
              "UPDATE checkout_operations SET state='COMPENSATING',error_status=?,error_message=? WHERE id=?",
              code,
              "Checkout validation failed; inventory will be restored",
              id
            );
            products.release(id);
            state(id, "FAILED");
          }
          throw e;
        }
      }
      products.finish(id);
      OrderView result = orders.settleCheckout(orderId, r);
      state(id, "COMPLETED");
      return result;
    } finally {
      db.update(
        "UPDATE checkout_operations SET lease_owner=NULL,lease_until=NULL WHERE id=? AND lease_owner=?",
        id,
        owner
      );
    }
  }

  @Scheduled(fixedDelayString = "${app.recovery-delay-ms:5000}")
  public void recover() {
    for (String id : db.queryForList(
      "SELECT id FROM checkout_operations WHERE state NOT IN ('COMPLETED','FAILED') AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP(6)) ORDER BY created_at LIMIT 20",
      String.class
    ))
      try {
        execute(id);
      } catch (Exception e) {
        org.slf4j.LoggerFactory.getLogger(getClass()).warn(
          "CHECKOUT_RECOVERY_PENDING {} {}",
          id,
          e.getClass().getSimpleName()
        );
      }
  }
}
