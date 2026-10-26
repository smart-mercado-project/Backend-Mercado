package com.mercado.backend.auth.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "none", matchIfMissing = true)
public class LoggingMailProvider implements MailProvider {
  @Override
  public void sendPasswordResetCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes) {
    log.info(
        "[MAIL=none] Password reset code for '{}': {} (valid for {} min)",
        recipientEmail,
        code,
        validForMinutes);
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
