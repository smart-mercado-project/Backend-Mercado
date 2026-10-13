package com.mercado.backend.auth.application;

import com.mercado.backend.auth.config.RefreshTokenProperties;
import com.mercado.backend.auth.model.AuthSession;
import com.mercado.backend.auth.model.PasswordResetToken;
import com.mercado.backend.auth.model.RefreshToken;
import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.AuthSessionRepository;
import com.mercado.backend.auth.repository.PasswordResetTokenRepository;
import com.mercado.backend.auth.repository.RefreshTokenRepository;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.application.InvalidCredentialsException;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.ResourceConflictException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
  private static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(30);

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final JwtEncoder jwtEncoder;
  private final AuthSessionRepository sessions;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordResetTokenRepository passwordResetTokens;
  private final MailProvider mailProvider;
  private final RefreshTokenProperties refreshTokenProperties;
  private final String issuer;
  private final String audience;
  private final long tokenTtlSeconds;

  public AuthService(
      UserRepository users,
      PasswordEncoder passwordEncoder,
      JwtEncoder jwtEncoder,
      AuthSessionRepository sessions,
      RefreshTokenRepository refreshTokens,
      PasswordResetTokenRepository passwordResetTokens,
      MailProvider mailProvider,
      RefreshTokenProperties refreshTokenProperties,
      @Value("${app.security.jwt.issuer}") String issuer,
      @Value("${app.security.jwt.audience}") String audience,
      @Value("${app.security.jwt.access-token-ttl}") long tokenTtlSeconds) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwtEncoder = jwtEncoder;
    this.sessions = sessions;
    this.refreshTokens = refreshTokens;
    this.passwordResetTokens = passwordResetTokens;
    this.mailProvider = mailProvider;
    this.refreshTokenProperties = refreshTokenProperties;
    this.issuer = issuer;
    this.audience = audience;
    this.tokenTtlSeconds = tokenTtlSeconds;
  }

  @Transactional
  public IssuedAuthentication register(RegisterUserCommand command) {
    String email = User.normalizeEmail(command.email());
    if (passwordBytes(command.password()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw new InvalidOperationException(
          "PASSWORD_TOO_LONG",
          "Invalid password",
          "Password must be at most 72 bytes when encoded as UTF-8.");
    }
    if (users.existsByEmail(email)) {
      throw new ResourceConflictException(
          "EMAIL_ALREADY_REGISTERED",
          "Email already registered",
          "A user already exists for this email.");
    }
    User user =
        users.save(
            new User(
                command.firstName(),
                command.lastName(),
                email,
                passwordEncoder.encode(command.password())));
    return issueSession(user);
  }

  @Transactional
  public IssuedAuthentication login(LoginCommand command) {
    if (passwordBytes(command.password()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw invalidCredentials();
    }
    String email = User.normalizeEmail(command.email());
    User user =
        users
            .findByEmail(email)
            .filter(
                candidate ->
                    passwordEncoder.matches(command.password(), candidate.getPasswordHash()))
            .orElseThrow(this::invalidCredentials);
    return issueSession(user);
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
    return issueAuthentication(session.getUser(), nextRawToken, session.getExpiresAt());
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
  public void logoutAll(UUID userId) {
    sessions.revokeActiveSessionsForUser(userId, Instant.now());
  }

  private IssuedAuthentication issueSession(User user) {
    Instant now = Instant.now();
    Instant sessionExpiresAt = now.plusSeconds(refreshTokenProperties.sessionTtlSeconds());
    AuthSession session = sessions.saveAndFlush(new AuthSession(user, now, sessionExpiresAt));
    String rawRefreshToken = RefreshTokenSecrets.generate();
    refreshTokens.save(new RefreshToken(session, RefreshTokenSecrets.hash(rawRefreshToken), now));
    return issueAuthentication(user, rawRefreshToken, sessionExpiresAt);
  }

  private IssuedAuthentication issueAuthentication(
      User user, String rawRefreshToken, Instant sessionExpiresAt) {
    String accessToken = issueAccessToken(user);
    return new IssuedAuthentication(accessToken, rawRefreshToken, sessionExpiresAt);
  }

  private String issueAccessToken(User user) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(user.getId().toString())
            .audience(java.util.List.of(audience))
            .issuedAt(now)
            .expiresAt(now.plusSeconds(tokenTtlSeconds))
            .claim("email", user.getEmail())
            .claim("scope", "USER")
            .build();
    String token =
        jwtEncoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return token;
  }

  @Transactional
  public void forgotPassword(ForgotPasswordCommand command) {
    if (command.email() == null || command.email().isBlank()) {
      return;
    }
    String email = User.normalizeEmail(command.email());
    users
        .findByEmail(email)
        .ifPresent(
            user -> {
              Instant now = Instant.now();
              Instant expiresAt = now.plus(RESET_TOKEN_TTL);
              String rawToken = RefreshTokenSecrets.generate();
              String tokenHash = RefreshTokenSecrets.hash(rawToken);

              passwordResetTokens.save(new PasswordResetToken(user, tokenHash, now, expiresAt));
              mailProvider.sendPasswordResetEmail(user.getEmail(), rawToken);
            });
  }

  @Transactional
  public void resetPassword(ResetPasswordCommand command) {
    if (passwordBytes(command.newPassword()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw new InvalidOperationException(
          "PASSWORD_TOO_LONG",
          "Invalid password",
          "Password must be at most 72 bytes when encoded as UTF-8.");
    }

    String tokenHash = RefreshTokenSecrets.hash(command.token());
    PasswordResetToken resetToken =
        passwordResetTokens
            .findByTokenHashWithUser(tokenHash)
            .orElseThrow(
                () ->
                    new InvalidOperationException(
                        "INVALID_RESET_TOKEN",
                        "Invalid reset token",
                        "The reset token is invalid or has already been used."));

    Instant now = Instant.now();
    if (!resetToken.isValid(now)) {
      throw new InvalidOperationException(
          "EXPIRED_RESET_TOKEN",
          "Reset token expired or consumed",
          "The reset token has expired or has already been used.");
    }

    resetToken.markConsumed(now);
    User user = resetToken.getUser();
    user.changePassword(passwordEncoder.encode(command.newPassword()));
    users.save(user);

    // Revoke existing active sessions for security after password reset
    sessions.revokeActiveSessionsForUser(user.getId(), now);
  }

  private static int passwordBytes(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length;
  }

  private InvalidCredentialsException invalidCredentials() {
    return new InvalidCredentialsException(
        "INVALID_CREDENTIALS", "Invalid credentials", "Email or password is incorrect.");
  }
}
