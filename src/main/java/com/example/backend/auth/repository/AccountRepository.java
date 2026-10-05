package com.example.backend.auth.repository;

import com.example.backend.auth.model.Account;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, UUID> {
  Optional<Account> findByEmail(String email);

  boolean existsByEmail(String email);
}
