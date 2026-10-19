package com.example.backend.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.backend.auth.config.RefreshTokenProperties;
import com.example.backend.auth.model.Account;
import com.example.backend.auth.model.AuthSession;
import com.example.backend.auth.model.RefreshToken;
import com.example.backend.auth.repository.AccountRepository;
import com.example.backend.auth.repository.AuthSessionRepository;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.common.application.InvalidCredentialsException;
import com.example.backend.common.application.InvalidOperationException;
import com.example.backend.common.application.ResourceConflictException;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
  private static final String ISSUER = "http://localhost:8080";
  private static final String AUDIENCE = "backend-api";
  private static final long ACCESS_TOKEN_TTL = 900;
  private static final long SESSION_TTL = 3600;
  private static final String PASSWORD = "correct-horse-battery";

  @Mock AccountRepository accounts;
  @Mock JwtEncoder jwtEncoder;
  @Mock AuthSessionRepository sessions;
  @Mock RefreshTokenRepository refreshTokens;

  private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

  private AuthService service;

  @BeforeEach
  void setUp() {
    service =
        new AuthService(
            accounts,
            passwordEncoder,
            jwtEncoder,
            sessions,
            refreshTokens,
            new RefreshTokenProperties(SESSION_TTL, 0),
            ISSUER,
            AUDIENCE,
            ACCESS_TOKEN_TTL);
  }

  // ---------------------------------------------------------------- register

  @Test
  void registerCreatesAccountWithHashedPasswordAndIssuesTokens() {
    stubSuccessfulRegistration();
    Instant before = Instant.now();

    IssuedAuthentication result =
        service.register(new RegisterAccountCommand("  User@Example.TEST ", PASSWORD));

    Instant after = Instant.now();
    ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
    verify(accounts).save(account.capture());
    assertThat(account.getValue().getEmail()).isEqualTo("user@example.test");
    assertThat(account.getValue().getPasswordHash()).isNotEqualTo(PASSWORD);
    assertThat(passwordEncoder.matches(PASSWORD, account.getValue().getPasswordHash())).isTrue();

    assertThat(result.accessToken()).isEqualTo("access-token");
    assertThat(result.refreshToken()).isNotBlank();
    assertThat(result.sessionExpiresAt())
        .isBetween(before.plusSeconds(SESSION_TTL), after.plusSeconds(SESSION_TTL));
  }

  @Test
  void registerStoresOnlyTheHashOfTheRefreshToken() {
    stubSuccessfulRegistration();

    IssuedAuthentication result =
        service.register(new RegisterAccountCommand("user@example.test", PASSWORD));

    ArgumentCaptor<RefreshToken> stored = ArgumentCaptor.forClass(RefreshToken.class);
    verify(refreshTokens).save(stored.capture());
    assertThat(stored.getValue().getTokenHash())
        .isEqualTo(RefreshTokenSecrets.hash(result.refreshToken()))
        .isNotEqualTo(result.refreshToken());
  }

  @Test
  void registerIssuesAnAccessTokenWithTheExpectedClaims() {
    stubSuccessfulRegistration();

    service.register(new RegisterAccountCommand("user@example.test", PASSWORD));

    ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
    verify(accounts).save(account.capture());
    ArgumentCaptor<JwtEncoderParameters> parameters =
        ArgumentCaptor.forClass(JwtEncoderParameters.class);
    verify(jwtEncoder).encode(parameters.capture());
    JwtClaimsSet claims = parameters.getValue().getClaims();

    assertThat(claims.getClaimAsString("iss")).isEqualTo(ISSUER);
    assertThat(claims.getSubject()).isEqualTo(account.getValue().getId().toString());
    assertThat(claims.getAudience()).containsExactly(AUDIENCE);
    assertThat(claims.getClaimAsString("email")).isEqualTo("user@example.test");
    assertThat(claims.getClaimAsString("scope")).isEqualTo("USER");
    assertThat(Duration.between(claims.getIssuedAt(), claims.getExpiresAt()))
        .isEqualTo(Duration.ofSeconds(ACCESS_TOKEN_TTL));
  }

  @Test
  void registerChecksDuplicatesUsingTheNormalizedEmail() {
    when(accounts.existsByEmail("user@example.test")).thenReturn(true);

    assertThatThrownBy(
            () -> service.register(new RegisterAccountCommand(" USER@example.test ", PASSWORD)))
        .isInstanceOfSatisfying(
            ResourceConflictException.class,
            exception -> assertThat(exception.code()).isEqualTo("EMAIL_ALREADY_REGISTERED"));

    verify(accounts, never()).save(any(Account.class));
    verifyNoInteractions(sessions, refreshTokens, jwtEncoder);
  }

  @Test
  void registerRejectsPasswordsOver72BytesBeforeTouchingTheDatabase() {
    // 19 emoji = 76 bytes in UTF-8, even though it is only 19 "characters".
    String password = "🔥".repeat(19);

    assertThatThrownBy(
            () -> service.register(new RegisterAccountCommand("user@example.test", password)))
        .isInstanceOfSatisfying(
            InvalidOperationException.class,
            exception -> assertThat(exception.code()).isEqualTo("PASSWORD_TOO_LONG"));

    verifyNoInteractions(accounts, sessions, refreshTokens, jwtEncoder);
  }

  @Test
  void registerAcceptsPasswordsOfExactly72Bytes() {
    stubSuccessfulRegistration();

    IssuedAuthentication result =
        service.register(new RegisterAccountCommand("user@example.test", "a".repeat(72)));

    assertThat(result.accessToken()).isEqualTo("access-token");
  }

  // ------------------------------------------------------------------- login

  @Test
  void loginIssuesTokensForValidCredentialsIgnoringEmailCase() {
    Account account = new Account("user@example.test", passwordEncoder.encode(PASSWORD));
    when(accounts.findByEmail("user@example.test")).thenReturn(Optional.of(account));
    stubJwtEncoder();
    stubSessionPersistence();

    IssuedAuthentication result = service.login(new LoginCommand(" USER@Example.test ", PASSWORD));

    assertThat(result.accessToken()).isEqualTo("access-token");
    assertThat(result.refreshToken()).isNotBlank();
  }

  @Test
  void loginRejectsAWrongPassword() {
    Account account = new Account("user@example.test", passwordEncoder.encode(PASSWORD));
    when(accounts.findByEmail("user@example.test")).thenReturn(Optional.of(account));

    assertThatThrownBy(() -> service.login(new LoginCommand("user@example.test", "wrong-password")))
        .isInstanceOfSatisfying(
            InvalidCredentialsException.class,
            exception -> assertThat(exception.code()).isEqualTo("INVALID_CREDENTIALS"));

    verifyNoInteractions(sessions, refreshTokens, jwtEncoder);
  }

  @Test
  void loginRejectsUnknownEmailsWithTheSameError() {
    when(accounts.findByEmail("ghost@example.test")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.login(new LoginCommand("ghost@example.test", PASSWORD)))
        .isInstanceOfSatisfying(
            InvalidCredentialsException.class,
            exception -> assertThat(exception.code()).isEqualTo("INVALID_CREDENTIALS"));
  }

  @Test
  void loginTreatsOversizedPasswordsAsInvalidCredentialsWithoutLookingUpTheAccount() {
    assertThatThrownBy(() -> service.login(new LoginCommand("user@example.test", "🔥".repeat(19))))
        .isInstanceOf(InvalidCredentialsException.class);

    verifyNoInteractions(accounts);
  }

  // ----------------------------------------------------------------- refresh

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void refreshRejectsMissingTokensWithoutQueryingTheDatabase(String rawToken) {
    assertThatThrownBy(() -> service.refresh(rawToken))
        .isExactlyInstanceOf(InvalidRefreshTokenException.class);

    verifyNoInteractions(refreshTokens);
  }

  @Test
  void refreshRejectsUnknownTokens() {
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash("unknown")))
        .thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.refresh("unknown"))
        .isExactlyInstanceOf(InvalidRefreshTokenException.class);
  }

  @Test
  void refreshRotatesTheTokenWithinTheSameSession() {
    String raw = "raw-refresh-token";
    RefreshToken current = tokenFor(raw, Instant.now().plusSeconds(SESSION_TTL));
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash(raw)))
        .thenReturn(Optional.of(current));
    when(refreshTokens.saveAndFlush(any(RefreshToken.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    stubJwtEncoder();

    IssuedAuthentication result = service.refresh(raw);

    ArgumentCaptor<RefreshToken> next = ArgumentCaptor.forClass(RefreshToken.class);
    verify(refreshTokens).saveAndFlush(next.capture());
    assertThat(result.refreshToken()).isNotEqualTo(raw);
    assertThat(next.getValue().getTokenHash())
        .isEqualTo(RefreshTokenSecrets.hash(result.refreshToken()));
    assertThat(next.getValue().getSession()).isSameAs(current.getSession());
    assertThat(current.getConsumedAt()).isNotNull();
    assertThat(current.getReplacedById()).isEqualTo(next.getValue().getId());
    assertThat(current.getSession().getRevokedAt()).isNull();
    assertThat(result.sessionExpiresAt()).isEqualTo(current.getSession().getExpiresAt());
    assertThat(result.accessToken()).isEqualTo("access-token");
  }

  @Test
  void refreshReplayRevokesTheWholeSession() {
    String raw = "already-used-token";
    RefreshToken consumed = tokenFor(raw, Instant.now().plusSeconds(SESSION_TTL));
    consumed.markConsumed(Instant.now(), UUID.randomUUID());
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash(raw)))
        .thenReturn(Optional.of(consumed));

    assertThatThrownBy(() -> service.refresh(raw))
        .isExactlyInstanceOf(RefreshTokenReuseException.class);

    assertThat(consumed.getSession().getRevokedAt()).isNotNull();
    verify(refreshTokens, never()).saveAndFlush(any(RefreshToken.class));
  }

  @Test
  void refreshRejectsTokensOfExpiredSessions() {
    String raw = "expired-session-token";
    RefreshToken token = tokenFor(raw, Instant.now().minusSeconds(1));
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash(raw)))
        .thenReturn(Optional.of(token));

    assertThatThrownBy(() -> service.refresh(raw))
        .isExactlyInstanceOf(InvalidRefreshTokenException.class);

    assertThat(token.getConsumedAt()).isNull();
    verify(refreshTokens, never()).saveAndFlush(any(RefreshToken.class));
  }

  @Test
  void refreshRejectsTokensOfRevokedSessions() {
    String raw = "revoked-session-token";
    RefreshToken token = tokenFor(raw, Instant.now().plusSeconds(SESSION_TTL));
    token.getSession().revoke(Instant.now());
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash(raw)))
        .thenReturn(Optional.of(token));

    assertThatThrownBy(() -> service.refresh(raw))
        .isExactlyInstanceOf(InvalidRefreshTokenException.class);

    assertThat(token.getConsumedAt()).isNull();
  }

  // ------------------------------------------------------------------ logout

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" "})
  void logoutIgnoresMissingTokens(String rawToken) {
    service.logout(rawToken);

    verifyNoInteractions(refreshTokens);
  }

  @Test
  void logoutRevokesTheSessionOfTheGivenToken() {
    String raw = "logout-token";
    RefreshToken token = tokenFor(raw, Instant.now().plusSeconds(SESSION_TTL));
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash(raw)))
        .thenReturn(Optional.of(token));

    service.logout(raw);

    assertThat(token.getSession().getRevokedAt()).isNotNull();
  }

  @Test
  void logoutWithAnUnknownTokenIsSilentlyAccepted() {
    when(refreshTokens.findByTokenHashForUpdate(RefreshTokenSecrets.hash("unknown")))
        .thenReturn(Optional.empty());

    assertThatCode(() -> service.logout("unknown")).doesNotThrowAnyException();
  }

  @Test
  void logoutAllRevokesEveryActiveSessionOfTheAccount() {
    UUID accountId = UUID.randomUUID();

    service.logoutAll(accountId);

    verify(sessions).revokeActiveSessionsForAccount(eq(accountId), any(Instant.class));
  }

  // ----------------------------------------------------------------- helpers

  private void stubSuccessfulRegistration() {
    when(accounts.existsByEmail(any(String.class))).thenReturn(false);
    when(accounts.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
    stubSessionPersistence();
    stubJwtEncoder();
  }

  private void stubSessionPersistence() {
    when(sessions.saveAndFlush(any(AuthSession.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(refreshTokens.save(any(RefreshToken.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  private void stubJwtEncoder() {
    Jwt jwt = Jwt.withTokenValue("access-token").header("alg", "HS256").claim("sub", "x").build();
    when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(jwt);
  }

  private RefreshToken tokenFor(String rawToken, Instant sessionExpiresAt) {
    Instant now = Instant.now();
    Account account = new Account("user@example.test", "hash");
    AuthSession session = new AuthSession(account, now, sessionExpiresAt);
    return new RefreshToken(session, RefreshTokenSecrets.hash(rawToken), now);
  }
}
