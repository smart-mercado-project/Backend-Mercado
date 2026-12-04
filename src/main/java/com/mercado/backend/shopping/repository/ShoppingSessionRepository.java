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

  /**
   * Oldest idle active sessions whose owner has a device. Sessions without one are left out, so
   * they cannot fill every batch and keep the others from being reached.
   */
  @Query(
      """
      select s from ShoppingSession s
      where s.status = ACTIVE and s.idleReminderSentAt is null and s.lastActivityAt < :idleBefore
        and exists (select 1 from PushDevice d where d.userId = s.userId)
      order by s.lastActivityAt
      """)
  List<ShoppingSession> findIdle(Instant idleBefore, Pageable page);

  /** Reserves the reminder: only one caller gets 1 back, even with several instances running. */
  @Transactional
  @Modifying
  @Query(
      """
      update ShoppingSession s set s.idleReminderSentAt = :now
      where s.id = :id and s.status = ACTIVE and s.idleReminderSentAt is null
        and s.lastActivityAt < :idleBefore
        and exists (select 1 from PushDevice d where d.userId = s.userId)
      """)
  int claimIdleReminder(UUID id, Instant now, Instant idleBefore);

  @Transactional
  @Modifying
  @Query("update ShoppingSession s set s.idleReminderSentAt = null where s.id = :id")
  int releaseIdleReminder(UUID id);
}
