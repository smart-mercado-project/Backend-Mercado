package com.mercado.backend.shopping.repository;

import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.model.ShoppingSessionStatus;
import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ShoppingSessionRepository extends JpaRepository<ShoppingSession, UUID> {
  Optional<ShoppingSession> findByIdAndUserId(UUID id, UUID userId);

  Optional<ShoppingSession> findFirstByUserIdAndStatus(UUID userId, ShoppingSessionStatus status);

  /** Locks the session row so cart changes and completion of one trip run one at a time. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from ShoppingSession s where s.id = :id and s.userId = :userId")
  Optional<ShoppingSession> lockByIdAndUserId(UUID id, UUID userId);

  @Query(
      """
      select s from ShoppingSession s
      where s.status = :status and s.idleReminderSentAt is null and s.lastActivityAt < :idleBefore
      order by s.lastActivityAt
      """)
  List<ShoppingSession> findIdle(ShoppingSessionStatus status, Instant idleBefore, Pageable page);

  /** Reserves the reminder: only one caller gets 1 back, even with several instances running. */
  @Transactional 
  @Modifying
  @Query(
      """
      update ShoppingSession s set s.idleReminderSentAt = :now
      where s.id = :id and s.status = :status and s.idleReminderSentAt is null
        and s.lastActivityAt < :idleBefore
      """)
  int claimIdleReminder(UUID id, ShoppingSessionStatus status, Instant now, Instant idleBefore);

  @Transactional
  @Modifying
  @Query("update ShoppingSession s set s.idleReminderSentAt = null where s.id = :id")
  int releaseIdleReminder(UUID id);
}
