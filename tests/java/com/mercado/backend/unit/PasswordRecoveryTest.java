package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mercado.backend.auth.application.AuthService;
import com.mercado.backend.auth.application.ForgotPasswordCommand;
import com.mercado.backend.auth.application.MailProvider;
import com.mercado.backend.auth.application.ResetPasswordCommand;
import com.mercado.backend.auth.application.VerifyResetCodeCommand;
import com.mercado.backend.auth.config.RefreshTokenProperties;
import com.mercado.backend.auth.model.PasswordResetCode;
import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.AuthSessionRepository;
import com.mercado.backend.auth.repository.PasswordResetCodeRepository;
import com.mercado.backend.auth.repository.PendingRegistrationRepository;
import com.mercado.backend.auth.repository.RefreshTokenRepository;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.model.UserName;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

@ExtendWith(MockitoExtension.class)
class PasswordRecoveryTest {
  private static final String EMAIL = "registered@example.com";
  private static final String NEW_PASSWORD = "brand-new-secure-password";

  @Mock private UserRepository users;
  @Mock private PendingRegistrationRepository pendingRegistrations;
  @Mock private JwtEncoder jwtEncoder;
  @Mock private AuthSessionRepository sessions;
  @Mock private RefreshTokenRepository refreshTokens;
  @Mock private PasswordResetCodeRepository passwordResetCodes;
  @Mock private MailProvider mailProvider;
  @Mock private ApplicationEventPublisher events;

  private final MutableClock clock = new MutableClock(Instant.parse("2026-10-26T12:00:00Z"));
  private final Map<UUID, PasswordResetCode> storedCodes = new HashMap<>();
  private User user;
  private AuthService authService;

  @BeforeEach
  void setUp() {
    user = new User(new UserName("Test", "User"), EMAIL, "old-hash", null);
    lenient().when(users.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(user));
    lenient()
        .when(passwordResetCodes.findById(any()))
        .thenAnswer(call -> Optional.ofNullable(storedCodes.get(call.<UUID>getArgument(0))));
    lenient()
        .when(passwordResetCodes.save(any()))
        .thenAnswer(
            call -> {
              PasswordResetCode code = call.getArgument(0);
              storedCodes.put(code.getUserId(), code);
              return code;
            });
    lenient()
        .doAnswer(call -> storedCodes.remove(call.<UUID>getArgument(0)))
        .when(passwordResetCodes)
        .deleteById(any());

    authService =
        new AuthService(
            users,
            pendingRegistrations,
            new PrefixPasswordEncoder(),
            jwtEncoder,
            sessions,
            refreshTokens,
            passwordResetCodes,
            mailProvider,
            new RefreshTokenProperties(7776000L, 2592000L),
            clock,
            events,
            "http://test-issuer",
            "backend-api",
            900L);
  }

  @Test
  @DisplayName("forgotPassword emails a six-digit code when the user exists")
  void forgotPasswordEmailsACode() {
    String code = requestCode();

    assertThat(code).matches("\\d{6}");
    assertThat(storedCodes.get(user.getId()).getCodeHash()).isEqualTo("hash:" + code);
  }

  @Test
  @DisplayName("forgotPassword does nothing when the user does not exist")
  void forgotPasswordIgnoresUnknownEmails() {
    when(users.findByEmailForUpdate("nobody@example.com")).thenReturn(Optional.empty());

    authService.forgotPassword(new ForgotPasswordCommand("nobody@example.com"));

    verify(passwordResetCodes, never()).save(any());
    verify(mailProvider, never())
        .sendPasswordResetCodeEmail(anyString(), anyString(), anyString(), anyInt());
  }

  @Test
  @DisplayName("A new code is not sent within 30 seconds; a later one replaces the previous code")
  void resendIntervalAndReplacement() {
    String first = requestCode();

    clock.advance(Duration.ofSeconds(29));
    authService.forgotPassword(new ForgotPasswordCommand(EMAIL));
    verify(mailProvider, times(1))
        .sendPasswordResetCodeEmail(anyString(), anyString(), anyString(), anyInt());

    clock.advance(Duration.ofSeconds(1));
    String second = requestCode();

    if (!first.equals(second)) {
      assertInvalid(() -> verifyCode(first));
    }
    verifyCode(second);
  }

  @Test
  @DisplayName("At most five codes are sent per hour; the limit resets when the hour ends")
  void hourlySendLimit() {
    for (int sent = 1; sent <= PasswordResetCode.MAX_SENDS_PER_WINDOW; sent++) {
      authService.forgotPassword(new ForgotPasswordCommand(EMAIL));
      clock.advance(Duration.ofMinutes(1));
    }
    authService.forgotPassword(new ForgotPasswordCommand(EMAIL));
    verify(mailProvider, times(5))
        .sendPasswordResetCodeEmail(anyString(), anyString(), anyString(), anyInt());

    clock.advance(Duration.ofMinutes(55));
    authService.forgotPassword(new ForgotPasswordCommand(EMAIL));
    verify(mailProvider, times(6))
        .sendPasswordResetCodeEmail(anyString(), anyString(), anyString(), anyInt());
    assertThat(storedCodes.get(user.getId()).getSendCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("Five wrong codes exhaust the code, and the row stays to keep the hourly count")
  void wrongCodesExhaustTheCode() {
    String code = requestCode();
    String wrong = "000000".equals(code) ? "111111" : "000000";

    for (int attempt = 1; attempt <= 5; attempt++) {
      assertInvalid(() -> verifyCode(wrong));
    }

    assertInvalid(() -> verifyCode(code));
    assertThat(storedCodes).containsKey(user.getId());
  }

  @Test
  @DisplayName("An expired code is rejected")
  void expiredCodeIsRejected() {
    String code = requestCode();

    clock.advance(Duration.ofMinutes(10));

    assertInvalid(() -> verifyCode(code));
  }

  @Test
  @DisplayName("A code for an unknown email is rejected like a wrong one")
  void unknownEmailIsRejected() {
    when(users.findByEmailForUpdate("nobody@example.com")).thenReturn(Optional.empty());

    assertInvalid(
        () ->
            authService.verifyPasswordResetCode(
                new VerifyResetCodeCommand("nobody@example.com", "123456")));
  }

  @Test
  @DisplayName("resetPassword replaces the password, consumes the code, and revokes sessions")
  void resetPasswordConsumesTheCode() {
    String code = requestCode();
    verifyCode(code);

    authService.resetPassword(new ResetPasswordCommand(EMAIL, code, NEW_PASSWORD));

    assertThat(user.getPasswordHash()).isEqualTo("hash:" + NEW_PASSWORD);
    assertThat(storedCodes).doesNotContainKey(user.getId());
    verify(users).save(user);
    verify(sessions).revokeActiveSessionsForUser(user.getId(), clock.instant());
    assertInvalid(
        () -> authService.resetPassword(new ResetPasswordCommand(EMAIL, code, NEW_PASSWORD)));
  }

  @Test
  @DisplayName("A password over 72 bytes is rejected without using up an attempt")
  void longPasswordDoesNotUseAnAttempt() {
    String code = requestCode();

    assertThatThrownBy(
            () -> authService.resetPassword(new ResetPasswordCommand(EMAIL, code, "🔥".repeat(19))))
        .isInstanceOf(InvalidOperationException.class)
        .hasFieldOrPropertyWithValue("code", "PASSWORD_TOO_LONG");
    assertThat(storedCodes.get(user.getId()).getFailedAttempts()).isZero();
  }

  private String requestCode() {
    authService.forgotPassword(new ForgotPasswordCommand(EMAIL));
    ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
    verify(mailProvider, atLeastOnce())
        .sendPasswordResetCodeEmail(eq(EMAIL), eq("Test"), code.capture(), eq(10));
    return code.getValue();
  }

  private void verifyCode(String code) {
    authService.verifyPasswordResetCode(new VerifyResetCodeCommand(EMAIL, code));
  }

  private static void assertInvalid(Runnable call) {
    assertThatThrownBy(call::run)
        .isInstanceOf(InvalidOperationException.class)
        .hasFieldOrPropertyWithValue("code", "INVALID_RESET_CODE");
  }

  /** Makes hashes readable in assertions; matching is still exact. */
  private static final class PrefixPasswordEncoder implements PasswordEncoder {
    @Override
    public String encode(CharSequence rawPassword) {
      return "hash:" + rawPassword;
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
      return ("hash:" + rawPassword).equals(encodedPassword);
    }
  }

  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
