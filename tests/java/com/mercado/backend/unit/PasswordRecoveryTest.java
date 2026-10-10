package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mercado.backend.auth.application.AuthService;
import com.mercado.backend.auth.application.ForgotPasswordCommand;
import com.mercado.backend.auth.application.MailProvider;
import com.mercado.backend.auth.application.RefreshTokenSecrets;
import com.mercado.backend.auth.application.ResetPasswordCommand;
import com.mercado.backend.auth.config.RefreshTokenProperties;
import com.mercado.backend.auth.model.PasswordResetToken;
import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.AuthSessionRepository;
import com.mercado.backend.auth.repository.PasswordResetTokenRepository;
import com.mercado.backend.auth.repository.RefreshTokenRepository;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.application.InvalidOperationException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

@ExtendWith(MockitoExtension.class)
class PasswordRecoveryTest {

  @Mock private UserRepository users;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private JwtEncoder jwtEncoder;
  @Mock private AuthSessionRepository sessions;
  @Mock private RefreshTokenRepository refreshTokens;
  @Mock private PasswordResetTokenRepository passwordResetTokens;
  @Mock private MailProvider mailProvider;

  private AuthService authService;

  @BeforeEach
  void setUp() {
    RefreshTokenProperties refreshTokenProperties =
        new RefreshTokenProperties(7776000L, 2592000L, "0 20 3 * * *");
    authService =
        new AuthService(
            users,
            passwordEncoder,
            jwtEncoder,
            sessions,
            refreshTokens,
            passwordResetTokens,
            mailProvider,
            refreshTokenProperties,
            "http://test-issuer",
            "backend-api",
            900L);
  }

  @Test
  @DisplayName("forgotPassword sends email when user exists")
  void forgotPasswordSendsEmailWhenUserExists() {
    String email = "registered@example.com";
    User user = new User(email, "existing_encoded_hash");

    when(users.findByEmail(email)).thenReturn(Optional.of(user));

    authService.forgotPassword(new ForgotPasswordCommand(email));

    verify(passwordResetTokens).save(any(PasswordResetToken.class));
    verify(mailProvider).sendPasswordResetEmail(eq(email), any(String.class));
  }

  @Test
  @DisplayName("forgotPassword does nothing when user does not exist (prevents enumeration)")
  void forgotPasswordSilentlySucceedsWhenUserDoesNotExist() {
    String email = "nonexistent@example.com";
    when(users.findByEmail(email)).thenReturn(Optional.empty());

    authService.forgotPassword(new ForgotPasswordCommand(email));

    verify(passwordResetTokens, never()).save(any());
    verify(mailProvider, never()).sendPasswordResetEmail(any(), any());
  }

  @Test
  @DisplayName("resetPassword updates user password and consumes token when token is valid")
  void resetPasswordUpdatesPasswordAndConsumesToken() {
    String rawToken = "my-secret-valid-token";
    String tokenHash = RefreshTokenSecrets.hash(rawToken);
    String newPassword = "brand-new-secure-password";
    String newHash = "encoded-brand-new-hash";

    User user = new User("user@example.com", "old-hash");
    Instant now = Instant.now();
    Instant expiresAt = now.plusSeconds(1800);
    PasswordResetToken resetToken = new PasswordResetToken(user, tokenHash, now, expiresAt);

    when(passwordResetTokens.findByTokenHashWithUser(tokenHash)).thenReturn(Optional.of(resetToken));
    when(passwordEncoder.encode(newPassword)).thenReturn(newHash);

    authService.resetPassword(new ResetPasswordCommand(rawToken, newPassword));

    assertThat(resetToken.isConsumed()).isTrue();
    assertThat(user.getPasswordHash()).isEqualTo(newHash);
    verify(users).save(user);
    verify(sessions).revokeActiveSessionsForUser(eq(user.getId()), any(Instant.class));
  }

  @Test
  @DisplayName("resetPassword throws exception when token does not exist")
  void resetPasswordThrowsWhenTokenNotFound() {
    String rawToken = "unknown-token";
    String tokenHash = RefreshTokenSecrets.hash(rawToken);

    when(passwordResetTokens.findByTokenHashWithUser(tokenHash)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordCommand(rawToken, "new-password-123")))
        .isInstanceOf(InvalidOperationException.class)
        .hasMessageContaining("The reset token is invalid or has already been used");
  }

  @Test
  @DisplayName("resetPassword throws exception when token is expired")
  void resetPasswordThrowsWhenTokenExpired() {
    String rawToken = "expired-token";
    String tokenHash = RefreshTokenSecrets.hash(rawToken);

    User user = new User("user@example.com", "old-hash");
    Instant past = Instant.now().minusSeconds(3600);
    Instant expiredAt = Instant.now().minusSeconds(1800);
    PasswordResetToken resetToken = new PasswordResetToken(user, tokenHash, past, expiredAt);

    when(passwordResetTokens.findByTokenHashWithUser(tokenHash)).thenReturn(Optional.of(resetToken));

    assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordCommand(rawToken, "new-password-123")))
        .isInstanceOf(InvalidOperationException.class)
        .hasMessageContaining("The reset token has expired or has already been used");
  }

  @Test
  @DisplayName("resetPassword throws exception when token has already been consumed")
  void resetPasswordThrowsWhenTokenAlreadyConsumed() {
    String rawToken = "already-used-token";
    String tokenHash = RefreshTokenSecrets.hash(rawToken);

    User user = new User("user@example.com", "old-hash");
    Instant now = Instant.now();
    Instant expiresAt = now.plusSeconds(1800);
    PasswordResetToken resetToken = new PasswordResetToken(user, tokenHash, now, expiresAt);
    resetToken.markConsumed(now.minusSeconds(60));

    when(passwordResetTokens.findByTokenHashWithUser(tokenHash)).thenReturn(Optional.of(resetToken));

    assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordCommand(rawToken, "new-password-123")))
        .isInstanceOf(InvalidOperationException.class)
        .hasMessageContaining("The reset token has expired or has already been used");
  }
}
