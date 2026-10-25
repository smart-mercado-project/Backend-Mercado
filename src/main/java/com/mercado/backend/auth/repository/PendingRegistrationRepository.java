package com.mercado.backend.auth.repository;

import com.mercado.backend.auth.model.PendingRegistration;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PendingRegistrationRepository extends JpaRepository<PendingRegistration, UUID> {
  Optional<PendingRegistration> findByEmail(String email);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from PendingRegistration p where p.email = :email")
  Optional<PendingRegistration> findByEmailForUpdate(@Param("email") String email);

  @Modifying
  @Query("delete from PendingRegistration p where p.expiresAt < :now")
  int deleteExpired(@Param("now") Instant now);
}
