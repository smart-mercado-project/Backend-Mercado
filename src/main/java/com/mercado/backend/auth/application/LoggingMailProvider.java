package com.mercado.backend.auth.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "none", matchIfMissing = true)
public class LoggingMailProvider implements MailProvider {
  @Override
  public void sendPasswordResetEmail(String recipientEmail, String resetToken) {
    log.info(
        "[Transactional Email] Password reset requested for '{}'. Reset token: '{}'. Link: 'https://mercadobackend.app/reset-password?token={}'",
        recipientEmail,
        resetToken,
        resetToken);
  }

  @Override
  public void sendVerificationCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes) {
    log.info(
        "[MAIL=none] Verification code for '{}': {} (valid for {} min)",
        recipientEmail,
        code,
        validForMinutes);
  }
}
