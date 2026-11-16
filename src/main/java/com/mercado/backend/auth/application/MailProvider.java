package com.mercado.backend.auth.application;

public interface MailProvider {
  void sendPasswordResetCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes);

  void sendVerificationCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes);
}
