package com.mercado.backend.auth.application;

public interface MailProvider {
  void sendPasswordResetEmail(String recipientEmail, String resetToken);

  void sendVerificationCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes);
}
