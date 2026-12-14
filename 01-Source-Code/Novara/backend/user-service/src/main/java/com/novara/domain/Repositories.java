package com.novara.domain;

import com.novara.domain.Model.*;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public final class Repositories {

  public interface Users extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {
    Optional<User> findByEmail(String email);
    long countByRole(Role role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.id=:id")
    Optional<User> lock(@Param("id") Long id);
  }

  public interface Sessions extends JpaRepository<Session, Long> {
    List<Session> findByUserIdAndRevokedFalse(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Session> findByRefreshHash(String hash);
  }

  public interface Subscriptions extends JpaRepository<Subscription, Long> {
    boolean existsByEmail(String email);
  }
}
