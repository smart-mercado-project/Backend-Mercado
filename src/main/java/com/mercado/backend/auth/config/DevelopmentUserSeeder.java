package com.mercado.backend.auth.config;

import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.model.UserName;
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
  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final SeedProperties seedProperties;

  @Bean
  ApplicationRunner seedDevelopmentUser() {
    return args -> createDemoUser();
  }

  @Transactional
  void createDemoUser() {
    String email = User.normalizeEmail(seedProperties.email());
    if (!users.existsByEmail(email)) {
      users.save(
          new User(
              new UserName(seedProperties.firstName(), seedProperties.lastName()),
              email,
              passwordEncoder.encode(seedProperties.password()),
              seedProperties.defaultBudgetAmount()));
    }
  }
}
