package com.example.backend.auth.config;

import com.example.backend.auth.model.Account;
import com.example.backend.auth.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Configuration
@Profile("dev")
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
@RequiredArgsConstructor
public class DevelopmentUserSeeder {
  private final AccountRepository accounts;
  private final PasswordEncoder passwordEncoder;
  private final SeedProperties seedProperties;

  @Bean
  ApplicationRunner seedDevelopmentUser() {
    return args -> createDemoAccount();
  }

  @Transactional
  void createDemoAccount() {
    String email = Account.normalizeEmail(seedProperties.email());
    if (!accounts.existsByEmail(email)) {
      accounts.save(new Account(email, passwordEncoder.encode(seedProperties.password())));
    }
  }
}
