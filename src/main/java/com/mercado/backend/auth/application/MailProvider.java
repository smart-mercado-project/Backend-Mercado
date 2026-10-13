package com.mercado.backend.auth.application;

public interface MailProvider {
  void sendPasswordResetEmail(String recipientEmail, String resetToken);
}
