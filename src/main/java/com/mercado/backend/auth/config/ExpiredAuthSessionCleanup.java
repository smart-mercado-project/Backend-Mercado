package com.mercado.backend.auth.config;

import com.mercado.backend.auth.model.PasswordResetCode;
import com.mercado.backend.auth.repository.AuthSessionRepository;
import com.mercado.backend.auth.repository.PasswordResetCodeRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ExpiredAuthSessionCleanup {
  private final AuthSessionRepository sessions;
  private final PasswordResetCodeRepository passwordResetCodes;
  private final RefreshTokenProperties properties;

  @Scheduled(cron = "${app.security.refresh-token.cleanup-cron:0 20 3 * * *}", zone = "UTC")
  @Transactional
  public void removeExpiredSessionHistory() {
    Instant cutoff = Instant.now().minusSeconds(properties.cleanupRetentionSeconds());
    sessions.deleteExpiredSessions(cutoff);
    Instant now = Instant.now();
    passwordResetCodes.deleteExpired(now, now.minus(PasswordResetCode.SEND_WINDOW));
  }
}
