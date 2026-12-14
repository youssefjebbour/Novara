package com.novara.domain;

import com.novara.domain.Model.*;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public final class Repositories {

  public interface Categories extends JpaRepository<Category, Long> {}

  public interface Products extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
    boolean existsBySku(String sku);

    boolean existsByCategoryId(Long categoryId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id=:id")
    Optional<Product> lock(@Param("id") Long id);
  }

  public interface Inventories extends JpaRepository<Inventory, Long> {
    Optional<Inventory> findByProductId(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inventory i where i.product.id=:id")
    Optional<Inventory> lockByProductId(@Param("id") Long id);
  }

  public interface Movements extends JpaRepository<Movement, Long>, JpaSpecificationExecutor<Movement> {}
}
