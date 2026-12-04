package com.mercado.backend.auth.application;

import com.mercado.backend.auth.config.RefreshTokenProperties;
import com.mercado.backend.auth.model.AuthSession;
import com.mercado.backend.auth.model.PasswordResetCode;
import com.mercado.backend.auth.model.PendingRegistration;
import com.mercado.backend.auth.model.RefreshToken;
import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.AuthSessionRepository;
import com.mercado.backend.auth.repository.PasswordResetCodeRepository;
import com.mercado.backend.auth.repository.PendingRegistrationRepository;
import com.mercado.backend.auth.repository.RefreshTokenRepository;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.application.AllSessionsRevokedEvent;
import com.mercado.backend.common.application.InvalidCredentialsException;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.ResourceConflictException;
import com.mercado.backend.common.application.TooManyRequestsException;
import com.mercado.backend.common.model.UserName;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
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
  private static final int MAX_VERIFICATION_ATTEMPTS = 5;

  private final UserRepository users;
  private final PendingRegistrationRepository pendingRegistrations;
  private final PasswordEncoder passwordEncoder;
  private final JwtEncoder jwtEncoder;
  private final AuthSessionRepository sessions;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordResetCodeRepository passwordResetCodes;
  private final MailProvider mailProvider;
  private final RefreshTokenProperties refreshTokenProperties;
  private final Clock clock;
  private final String issuer;
  private final String audience;
  private final long tokenTtlSeconds;

  /** Checked when no code exists, so an unknown email takes as long as a wrong code. */
  private final String unusableCodeHash;

  public AuthService(
      UserRepository users,
      PendingRegistrationRepository pendingRegistrations,
      PasswordEncoder passwordEncoder,
      JwtEncoder jwtEncoder,
      AuthSessionRepository sessions,
      RefreshTokenRepository refreshTokens,
      PasswordResetCodeRepository passwordResetCodes,
      MailProvider mailProvider,
      RefreshTokenProperties refreshTokenProperties,
      Clock clock,
      ApplicationEventPublisher events,
      @Value("${app.security.jwt.issuer}") String issuer,
      @Value("${app.security.jwt.audience}") String audience,
      @Value("${app.security.jwt.access-token-ttl}") long tokenTtlSeconds) {
    this.users = users;
    this.pendingRegistrations = pendingRegistrations;
    this.passwordEncoder = passwordEncoder;
    this.jwtEncoder = jwtEncoder;
    this.sessions = sessions;
    this.refreshTokens = refreshTokens;
    this.passwordResetCodes = passwordResetCodes;
    this.mailProvider = mailProvider;
    this.refreshTokenProperties = refreshTokenProperties;
    this.clock = clock;
    this.issuer = issuer;
    this.audience = audience;
    this.tokenTtlSeconds = tokenTtlSeconds;
    this.unusableCodeHash = passwordEncoder.encode(generateCode());
    this.events = events;
  }

  private static final int CODE_VALIDITY_MINUTES = 10;
  private static final Duration RESEND_INTERVAL = Duration.ofSeconds(30);
  private static final SecureRandom RANDOM = new SecureRandom();
  private final ApplicationEventPublisher events;

  @Transactional
  public void startRegistration(RegisterUserCommand command) {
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

    Instant now = Instant.now();
    Optional<PendingRegistration> existing = pendingRegistrations.findByEmail(email);
    if (existing.isPresent() && !existing.get().canResend(now, RESEND_INTERVAL)) {
      throw new TooManyRequestsException(
          "CODE_RESEND_TOO_SOON",
          "Too many requests",
          "Wait a moment before requesting a new code.");
    }

    UserName name = UserName.fromFullName(command.fullName());
    String code = generateCode();
    String codeHash = passwordEncoder.encode(code);
    String passwordHash = passwordEncoder.encode(command.password());
    Instant expiresAt = now.plus(Duration.ofMinutes(CODE_VALIDITY_MINUTES));

    PendingRegistration pending =
        existing
            .map(
                p -> {
                  p.restart(
                      name, passwordHash, command.acceptedTermsVersion(), codeHash, expiresAt);
                  return p;
                })
            .orElseGet(
                () ->
                    new PendingRegistration(
                        name,
                        email,
                        passwordHash,
                        command.acceptedTermsVersion(),
                        codeHash,
                        expiresAt));
    pendingRegistrations.save(pending);

    mailProvider.sendVerificationCodeEmail(email, name.firstName(), code, CODE_VALIDITY_MINUTES);
  }

  @Transactional(noRollbackFor = InvalidOperationException.class)
  public IssuedAuthentication verifyRegistration(VerifyRegistrationCommand command) {
    String email = User.normalizeEmail(command.email());
    PendingRegistration pending =
        pendingRegistrations.findByEmailForUpdate(email).orElseThrow(this::invalidCode);
    if (pending.isExpired(Instant.now())) {
      pendingRegistrations.delete(pending);
      throw new InvalidOperationException(
          "VERIFICATION_CODE_EXPIRED",
          "Code expired",
          "The verification code has expired. Start the registration again.");
    }

    if (!passwordEncoder.matches(command.code(), pending.getCodeHash())) {
      pending.registerFailedAttempt();
      if (pending.hasExceededAttempts(MAX_VERIFICATION_ATTEMPTS)) {
        pendingRegistrations.delete(pending);
        throw new InvalidOperationException(
            "TOO_MANY_VERIFICATION_ATTEMPTS",
            "Too many attempts",
            "Too many invalid codes. Start the registration again.");
      }
      pendingRegistrations.save(pending);
      throw invalidCode();
    }

    if (users.existsByEmail(email)) {
      throw new ResourceConflictException(
          "EMAIL_ALREADY_REGISTERED",
          "Email already registered",
          "A user already exists for this email.");
    }

    User user =
        new User(
            new UserName(pending.getFirstName(), pending.getLastName()),
            pending.getEmail(),
            pending.getPasswordHash(),
            null);
    // The acceptance counts from confirmation, when the account starts to exist.
    user.acceptTerms(pending.getAcceptedTermsVersion(), clock.instant());
    users.save(user);
    pendingRegistrations.delete(pending);
    return issueSession(user);
  }

  @Transactional
  public void resendVerificationCode(ResendVerificationCommand command) {
    String email = User.normalizeEmail(command.email());
    Optional<PendingRegistration> found = pendingRegistrations.findByEmailForUpdate(email);
    if (found.isEmpty()) {
      return;
    }

    PendingRegistration pending = found.get();
    Instant now = Instant.now();
    if (!pending.canResend(now, RESEND_INTERVAL)) {
      throw new TooManyRequestsException(
          "CODE_RESEND_TOO_SOON",
          "Too many requests",
          "Wait a moment before requesting a new code.");
    }

    String code = generateCode();
    pending.renewCode(
        passwordEncoder.encode(code), now.plus(Duration.ofMinutes(CODE_VALIDITY_MINUTES)));
    pendingRegistrations.save(pending);

    mailProvider.sendVerificationCodeEmail(
        email, pending.getFirstName(), code, CODE_VALIDITY_MINUTES);
  }

  private InvalidOperationException invalidCode() {
    return new InvalidOperationException(
        "INVALID_VERIFICATION_CODE", "Invalid code", "The verification code is invalid.");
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
    events.publishEvent(new AllSessionsRevokedEvent(userId));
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

  /**
   * Emails a password-reset code when the account exists. Returns silently when it does not, when a
   * code was sent too recently, or when the hourly limit is reached, so callers cannot tell these
   * cases apart.
   */
  @Transactional
  public void forgotPassword(ForgotPasswordCommand command) {
    Optional<User> found = users.findByEmailForUpdate(User.normalizeEmail(command.email()));
    if (found.isEmpty()) {
      return;
    }

    User user = found.get();
    Instant now = clock.instant();
    Optional<PasswordResetCode> existing = passwordResetCodes.findById(user.getId());
    if (existing.isPresent() && !existing.get().canSend(now, RESEND_INTERVAL)) {
      return;
    }

    String code = generateCode();
    String codeHash = passwordEncoder.encode(code);
    Instant expiresAt = now.plus(Duration.ofMinutes(CODE_VALIDITY_MINUTES));
    PasswordResetCode resetCode =
        existing
            .map(
                c -> {
                  c.renew(codeHash, now, expiresAt);
                  return c;
                })
            .orElseGet(() -> new PasswordResetCode(user.getId(), codeHash, now, expiresAt));
    passwordResetCodes.save(resetCode);

    mailProvider.sendPasswordResetCodeEmail(
        user.getEmail(), user.getFirstName(), code, CODE_VALIDITY_MINUTES);
  }

  /** Checks a password-reset code without consuming it; a wrong code uses up one attempt. */
  @Transactional(noRollbackFor = InvalidOperationException.class)
  public void verifyPasswordResetCode(VerifyResetCodeCommand command) {
    checkPasswordResetCode(command.email(), command.code(), clock.instant());
  }

  @Transactional(noRollbackFor = InvalidOperationException.class)
  public void resetPassword(ResetPasswordCommand command) {
    if (passwordBytes(command.newPassword()) > MAX_BCRYPT_PASSWORD_BYTES) {
      throw new InvalidOperationException(
          "PASSWORD_TOO_LONG",
          "Invalid password",
          "Password must be at most 72 bytes when encoded as UTF-8.");
    }

    Instant now = clock.instant();
    User user = checkPasswordResetCode(command.email(), command.code(), now);
    passwordResetCodes.deleteById(user.getId());
    user.changePassword(passwordEncoder.encode(command.newPassword()));
    users.save(user);

    // Revoke existing active sessions for security after password reset
    sessions.revokeActiveSessionsForUser(user.getId(), now);
    events.publishEvent(new AllSessionsRevokedEvent(user.getId()));
  }

  private User checkPasswordResetCode(String email, String code, Instant now) {
    Optional<User> user = users.findByEmailForUpdate(User.normalizeEmail(email));
    Optional<PasswordResetCode> resetCode =
        user.flatMap(u -> passwordResetCodes.findById(u.getId()))
            .filter(c -> c.isUsable(now, MAX_VERIFICATION_ATTEMPTS));
    if (resetCode.isEmpty()) {
      passwordEncoder.matches(code, unusableCodeHash);
      throw invalidResetCode();
    }
    if (!passwordEncoder.matches(code, resetCode.get().getCodeHash())) {
      resetCode.get().registerFailedAttempt();
      passwordResetCodes.save(resetCode.get());
      throw invalidResetCode();
    }
    return user.get();
  }

  private InvalidOperationException invalidResetCode() {
    return new InvalidOperationException(
        "INVALID_RESET_CODE",
        "Invalid code",
        "The code is invalid or has expired. Request a new code.");
  }

  private static int passwordBytes(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length;
  }

  private InvalidCredentialsException invalidCredentials() {
    return new InvalidCredentialsException(
        "INVALID_CREDENTIALS", "Invalid credentials", "Email or password is incorrect.");
  }

  private String generateCode() {
    return "%06d".formatted(RANDOM.nextInt(1_000_000));
  }
}
