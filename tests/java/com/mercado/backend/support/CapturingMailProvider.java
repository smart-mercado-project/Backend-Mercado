package com.mercado.backend.support;

import com.mercado.backend.auth.application.MailProvider;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CapturingMailProvider implements MailProvider {
  private final Map<String, String> lastCodes = new ConcurrentHashMap<>();
  private final Map<String, String> lastResetCodes = new ConcurrentHashMap<>();

  @Override
  public void sendVerificationCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes) {
    lastCodes.put(recipientEmail, code);
  }

  @Override
  public void sendPasswordResetCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes) {
    lastResetCodes.put(recipientEmail, code);
  }

  public String lastCodeFor(String email) {
    return lastCodes.get(email);
  }

  public String lastResetCodeFor(String email) {
    return lastResetCodes.get(email);
  }
}
