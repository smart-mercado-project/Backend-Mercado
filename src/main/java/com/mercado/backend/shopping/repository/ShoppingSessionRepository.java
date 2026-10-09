package com.mercado.backend.shopping.repository;

import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.model.ShoppingSessionStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ShoppingSessionRepository extends JpaRepository<ShoppingSession, UUID> {
  Optional<ShoppingSession> findByIdAndUserId(UUID id, UUID userId);

  Optional<ShoppingSession> findFirstByUserIdAndStatus(UUID userId, ShoppingSessionStatus status);

  /** Locks the session row so cart changes and completion of one trip run one at a time. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from ShoppingSession s where s.id = :id and s.userId = :userId")
  Optional<ShoppingSession> lockByIdAndUserId(UUID id, UUID userId);
}
