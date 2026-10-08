package com.mercado.backend.auth.config;

import com.mercado.backend.auth.repository.AuthSessionRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ExpiredAuthSessionCleanup {
  private final AuthSessionRepository sessions;
  private final RefreshTokenProperties properties;

  @Scheduled(cron = "${app.security.refresh-token.cleanup-cron:0 20 3 * * *}", zone = "UTC")
  @Transactional
  public void removeExpiredSessionHistory() {
    Instant cutoff = Instant.now().minusSeconds(properties.cleanupRetentionSeconds());
    sessions.deleteExpiredSessions(cutoff);
  }
}
