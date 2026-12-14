package com.novara.domain;

import com.novara.domain.Model.*;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public final class Repositories {

  public interface Addresses extends JpaRepository<Address, Long> {
    List<Address> findByUserIdOrderByCreatedAtDesc(Long id);
  }

  public interface Orders extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {
    Optional<Order> findByCustomerIdAndIdempotencyKey(Long customerId, String key);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id=:id")
    Optional<Order> lock(@Param("id") Long id);
  }

  public interface Payments extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {}

  public interface PaymentEvents extends JpaRepository<PaymentEvent, Long> {
    List<PaymentEvent> findByPaymentIdOrderByCreatedAtAsc(Long id);
  }

  public interface Shipments extends JpaRepository<Shipment, Long>, JpaSpecificationExecutor<Shipment> {
    @Query(value = "SELECT order_id FROM shipments WHERE id=:id", nativeQuery = true)
    Optional<Long> orderId(@Param("id") Long id);
  }

  public interface Histories extends JpaRepository<History, Long> {
    List<History> findByOrderIdOrderByCreatedAtAsc(Long id);
  }
}
