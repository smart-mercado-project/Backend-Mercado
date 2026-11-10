package com.mercado.backend.notification.repository;

import com.mercado.backend.notification.model.PushDevice;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PushDeviceRepository extends JpaRepository<PushDevice, UUID> {
  Optional<PushDevice> findByToken(String token);

  Optional<PushDevice> findByTokenAndUserId(String token, UUID userId);

  List<PushDevice> findByUserId(UUID userId);

  @Transactional
  @Modifying
  @Query("delete from PushDevice d where d.userId = :userId")
  int deleteAllByUserId(@Param("userId") UUID userId);

  @Transactional
  @Modifying
  @Query("delete from PushDevice d where d.token = :token")
  int deleteByToken(@Param("token") String token);
}
