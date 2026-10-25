package com.mercado.backend.integration.brevo;

import com.mercado.backend.auth.application.MailProvider;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.HtmlUtils;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "brevo")
public class BrevoMailProvider implements MailProvider {
  private static final String BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";

  private final BrevoProperties properties;
  private final RestClient http;

  public BrevoMailProvider(BrevoProperties properties, RestClient.Builder builder) {
    this.properties = properties;
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(Duration.ofSeconds(10));
    this.http =
        builder
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader("api-key", properties.apiKey() != null ? properties.apiKey() : "")
            .build();
  }

  @Override
  public void sendPasswordResetEmail(String recipientEmail, String resetToken) {
    String resetLink = properties.resetUrlPrefix() + resetToken;
    String htmlContent =
        """
        <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px;">
          <h2>Redefinição de Senha - Mercadô</h2>
          <p>Olá,</p>
          <p>Recebemos uma solicitação para redefinir a sua senha no aplicativo Mercadô.</p>
          <p>Para criar uma nova senha, clique no botão abaixo (este link expira em 30 minutos):</p>
          <p style="margin: 24px 0;">
            <a href="%s" style="background-color: #2e7d32; color: white; padding: 12px 24px; text-decoration: none; border-radius: 6px; font-weight: bold; display: inline-block;">Redefinir Minha Senha</a>
          </p>
          <p>Se preferir, copie e cole o link a seguir no seu navegador:</p>
          <p><a href="%s">%s</a></p>
          <p>Se você não solicitou a redefinição de senha, ignore este e-mail.</p>
          <hr style="border: none; border-top: 1px solid #eee; margin: 24px 0;" />
          <p style="color: #666; font-size: 12px;">Equipe Mercadô</p>
        </div>
        """
            .formatted(resetLink, resetLink, resetLink);

    Map<String, Object> payload =
        Map.of(
            "sender",
            Map.of("name", properties.senderName(), "email", properties.senderEmail()),
            "to",
            List.of(Map.of("email", recipientEmail)),
            "subject",
            "Redefinição de Senha - Mercadô",
            "htmlContent",
            htmlContent);

    try {
      http.post()
          .uri(BREVO_API_URL)
          .contentType(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .toBodilessEntity();
      log.info("Password reset email dispatched successfully via Brevo to '{}'", recipientEmail);
    } catch (Exception exception) {
      log.error("Failed to send password reset email via Brevo to '{}'", recipientEmail, exception);
    }
  }

  @Override
  public void sendVerificationCodeEmail(
      String recipientEmail, String firstName, String code, int validForMinutes) {
    String htmlContent =
        """
          <div style="font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px;">
            <h2>Confirme seu e-mail - Mercadô</h2>
            <p>Olá, %s!</p>
            <p>Use o código abaixo para concluir o seu cadastro (válido por %d minutos):</p>
            <p style="font-size: 32px; font-weight: bold; letter-spacing: 8px;">%s</p>
            <p>Se você não criou uma conta no Mercadô, ignore este e-mail.</p>
            <hr style="border: none; border-top: 1px solid #eee; margin: 24px 0;" />
            <p style="color: #666; font-size: 12px;">Equipe Mercadô</p>
          </div>
          """
            .formatted(HtmlUtils.htmlEscape(firstName), validForMinutes, code);
    try {
      send(recipientEmail, "Redefinição de Senha - Mercadô", htmlContent);
      log.info("Password reset email dispatched successfully via Brevo to '{}'", recipientEmail);
    } catch (Exception exception) {
      log.error("Failed to send password reset email via Brevo to '{}'", recipientEmail, exception);
    }
  }

  private void send(String recipientEmail, String subject, String htmlContent) {
    Map<String, Object> payload =
        Map.of(
            "sender",
            Map.of("name", properties.senderName(), "email", properties.senderEmail()),
            "to",
            List.of(Map.of("email", recipientEmail)),
            "subject",
            subject,
            "htmlContent",
            htmlContent);
    http.post()
        .uri(BREVO_API_URL)
        .contentType(MediaType.APPLICATION_JSON)
        .body(payload)
        .retrieve()
        .toBodilessEntity();
  }
}
