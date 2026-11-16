package com.mercado.backend.history.repository;

import com.mercado.backend.history.model.Purchase;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseRepository extends JpaRepository<Purchase, UUID> {
  Optional<Purchase> findByIdAndUserId(UUID id, UUID userId);

  Optional<Purchase> findBySourceSessionId(UUID sourceSessionId);

  Page<Purchase> findByUserIdOrderByCompletedAtDescIdDesc(UUID userId, Pageable pageable);

  @Query(
      "select p from Purchase p where p.userId = :userId"
          + " and p.completedAt >= :startInclusive and p.completedAt < :endExclusive"
          + " order by p.completedAt desc, p.id desc")
  Page<Purchase> findByUserIdAndCompletedAtRange(
      @Param("userId") UUID userId,
      @Param("startInclusive") Instant startInclusive,
      @Param("endExclusive") Instant endExclusive,
      Pageable pageable);

  @Query(
      "select p from Purchase p where p.userId = :userId"
          + " and p.completedAt >= :startInclusive and p.completedAt < :endExclusive"
          + " order by p.completedAt asc, p.id asc")
  List<Purchase> findAllByUserIdAndCompletedAtRange(
      @Param("userId") UUID userId,
      @Param("startInclusive") Instant startInclusive,
      @Param("endExclusive") Instant endExclusive);
}
