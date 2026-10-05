package com.example.backend.auth.application;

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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
  private static final int MAX_BCRYPT_PASSWORD_BYTES = 72;

  private final AccountRepository accounts;
  private final PasswordEncoder passwordEncoder;
  private final JwtEncoder jwtEncoder;
  private final AuthSessionRepository sessions;
  private final RefreshTokenRepository refreshTokens;
  private final RefreshTokenProperties refreshTokenProperties;
  private final String issuer;
  private final String audience;
  private final long tokenTtlSeconds;

  public AuthService(
      AccountRepository accounts,
      PasswordEncoder passwordEncoder,
      JwtEncoder jwtEncoder,
      AuthSessionRepository sessions,
      RefreshTokenRepository refreshTokens,
      RefreshTokenProperties refreshTokenProperties,
      @Value("${app.security.jwt.issuer}") String issuer,
      @Value("${app.security.jwt.audience}") String audience,
      @Value("${app.security.jwt.access-token-ttl}") long tokenTtlSeconds) {
    this.accounts = accounts;
    this.passwordEncoder = passwordEncoder;
    this.jwtEncoder = jwtEncoder;
    this.sessions = sessions;
    this.refreshTokens = refreshTokens;
    this.refreshTokenProperties = refreshTokenProperties;
    this.issuer = issuer;
    this.audience = audience;
    this.tokenTtlSeconds = tokenTtlSeconds;
  }

  @Transactional
  public IssuedAuthentication register(RegisterAccountCommand command) {
    String email = Account.normalizeEmail(command.email());
    if (passwordBytes(command.password()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw new InvalidOperationException(
          "PASSWORD_TOO_LONG",
          "Invalid password",
          "Password must be at most 72 bytes when encoded as UTF-8.");
    }
    if (accounts.existsByEmail(email)) {
      throw new ResourceConflictException(
          "EMAIL_ALREADY_REGISTERED",
          "Email already registered",
          "An account already exists for this email.");
    }
    Account account = accounts.save(new Account(email, passwordEncoder.encode(command.password())));
    return issueSession(account);
  }

  @Transactional
  public IssuedAuthentication login(LoginCommand command) {
    if (passwordBytes(command.password()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw invalidCredentials();
    }
    String email = Account.normalizeEmail(command.email());
    Account account =
        accounts
            .findByEmail(email)
            .filter(
                candidate ->
                    passwordEncoder.matches(command.password(), candidate.getPasswordHash()))
            .orElseThrow(this::invalidCredentials);
    return issueSession(account);
  }

  @Transactional(noRollbackFor = RefreshTokenReuseException.class)
  public IssuedAuthentication refresh(String rawRefreshToken) {
    if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
      throw new InvalidRefreshTokenException();
    }

    Instant now = Instant.now();
    RefreshToken current =
        refreshTokens
            .findByTokenHashForUpdate(RefreshTokenSecrets.hash(rawRefreshToken))
            .orElseThrow(InvalidRefreshTokenException::new);
    AuthSession session = current.getSession();

    if (current.getConsumedAt() != null) {
      session.revoke(now);
      throw new RefreshTokenReuseException();
    }
    if (!session.isActiveAt(now)) {
      throw new InvalidRefreshTokenException();
    }

    String nextRawToken = RefreshTokenSecrets.generate();
    RefreshToken next =
        refreshTokens.saveAndFlush(
            new RefreshToken(session, RefreshTokenSecrets.hash(nextRawToken), now));
    current.markConsumed(now, next.getId());
    return issueAuthentication(session.getAccount(), nextRawToken, session.getExpiresAt());
  }

  @Transactional
  public void logout(String rawRefreshToken) {
    if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
      return;
    }
    refreshTokens
        .findByTokenHashForUpdate(RefreshTokenSecrets.hash(rawRefreshToken))
        .ifPresent(token -> token.getSession().revoke(Instant.now()));
  }

  @Transactional
  public void logoutAll(UUID accountId) {
    sessions.revokeActiveSessionsForAccount(accountId, Instant.now());
  }

  private IssuedAuthentication issueSession(Account account) {
    Instant now = Instant.now();
    Instant sessionExpiresAt = now.plusSeconds(refreshTokenProperties.sessionTtlSeconds());
    AuthSession session = sessions.saveAndFlush(new AuthSession(account, now, sessionExpiresAt));
    String rawRefreshToken = RefreshTokenSecrets.generate();
    refreshTokens.save(new RefreshToken(session, RefreshTokenSecrets.hash(rawRefreshToken), now));
    return issueAuthentication(account, rawRefreshToken, sessionExpiresAt);
  }

  private IssuedAuthentication issueAuthentication(
      Account account, String rawRefreshToken, Instant sessionExpiresAt) {
    String accessToken = issueAccessToken(account);
    return new IssuedAuthentication(accessToken, rawRefreshToken, sessionExpiresAt);
  }

  private String issueAccessToken(Account account) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(account.getId().toString())
            .audience(java.util.List.of(audience))
            .issuedAt(now)
            .expiresAt(now.plusSeconds(tokenTtlSeconds))
            .claim("email", account.getEmail())
            .claim("scope", "USER")
            .build();
    String token =
        jwtEncoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return token;
  }

  private static int passwordBytes(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length;
  }

  private InvalidCredentialsException invalidCredentials() {
    return new InvalidCredentialsException(
        "INVALID_CREDENTIALS", "Invalid credentials", "Email or password is incorrect.");
  }
}
