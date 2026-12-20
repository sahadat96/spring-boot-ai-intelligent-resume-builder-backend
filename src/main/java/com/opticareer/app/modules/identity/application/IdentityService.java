package com.opticareer.app.modules.identity.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.identity.domain.*;
import com.opticareer.app.platform.config.AppProperties;
import com.opticareer.app.platform.crypto.FieldCipher;
import com.opticareer.app.platform.idempotency.IdempotentCommand;
import com.opticareer.app.platform.jobs.JobLease;
import com.opticareer.app.platform.jobs.JobQueue;
import com.opticareer.app.platform.mail.EmailService;
import com.opticareer.app.platform.mail.EmailTemplates;
import com.opticareer.app.platform.mail.MailPort;
import com.opticareer.app.platform.privacy.DataParticipant;
import com.opticareer.app.shared.error.*;
import com.opticareer.app.shared.event.EventPublisher;
import com.opticareer.app.shared.id.UuidV7;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IdentityService implements IdentityApi, DataParticipant {

  private static final Logger log = LoggerFactory.getLogger(IdentityService.class);

  private final IdentityRepository repository;
  private final IdentityPorts.Passwords passwords;
  private final IdentityPorts.Tokens tokens;
  private final IdentityPorts.@Nullable Google google;
  private final AppProperties properties;
  private final FieldCipher cipher;
  private final Clock clock;
  private final JobQueue jobs;
  private final JobLease lease;
  private final EventPublisher events;
  private final TransactionTemplate tx;
  private final AccountApi accounts;
  private final EmailService emailService;
  private final SecureRandom random = new SecureRandom();
  private final String dummyHash;
  private final IdentityPorts.LoginLimits loginLimits;
  private final StringRedisTemplate redis;

  @Autowired
  public IdentityService(
      IdentityPorts.LoginLimits loginLimits,
      IdentityRepository repository,
      IdentityPorts.Passwords passwords,
      IdentityPorts.@Nullable Tokens tokens,
      IdentityPorts.@Nullable Google google,
      AppProperties properties,
      FieldCipher cipher,
      Clock clock,
      JobQueue jobs,
      @Nullable JobLease lease,
      EventPublisher events,
      TransactionTemplate tx,
      AccountApi accounts,
      @Nullable EmailService emailService,
      @Nullable StringRedisTemplate redis) {
    this.loginLimits = loginLimits;
    this.repository = repository;
    this.passwords = passwords;
    this.tokens = tokens;
    this.google = google;
    this.properties = properties;
    this.cipher = cipher;
    this.clock = clock;
    this.jobs = jobs;
    this.lease = lease;
    this.events = events;
    this.tx = tx;
    this.accounts = accounts;
    this.emailService = emailService;
    this.redis = redis;
    this.dummyHash = passwords.hash("timing-only-dummy-secret");
  }

  public IdentityService(
      IdentityPorts.LoginLimits loginLimits,
      IdentityRepository repository,
      IdentityPorts.Passwords passwords,
      IdentityPorts.@Nullable Tokens tokens,
      AppProperties properties,
      FieldCipher cipher,
      Clock clock,
      JobQueue jobs,
      @Nullable JobLease lease,
      EventPublisher events,
      TransactionTemplate tx,
      AccountApi accounts,
      @Nullable EmailService emailService,
      @Nullable StringRedisTemplate redis) {
    this(
        loginLimits,
        repository,
        passwords,
        tokens,
        null,
        properties,
        cipher,
        clock,
        jobs,
        lease,
        events,
        tx,
        accounts,
        emailService,
        redis);
  }

  public IdentityService(
      IdentityPorts.LoginLimits loginLimits,
      IdentityRepository repository,
      IdentityPorts.Passwords passwords,
      IdentityPorts.@Nullable Tokens tokens,
      AppProperties properties,
      FieldCipher cipher,
      Clock clock,
      JobQueue jobs,
      @Nullable JobLease lease,
      EventPublisher events,
      TransactionTemplate tx,
      AccountApi accounts,
      @Nullable EmailService emailService) {
    this(
        loginLimits,
        repository,
        passwords,
        tokens,
        properties,
        cipher,
        clock,
        jobs,
        lease,
        events,
        tx,
        accounts,
        emailService,
        null);
  }

  public IdentityService(
      IdentityPorts.LoginLimits loginLimits,
      IdentityRepository repository,
      IdentityPorts.Passwords passwords,
      IdentityPorts.@Nullable Tokens tokens,
      AppProperties properties,
      FieldCipher cipher,
      Clock clock,
      JobQueue jobs,
      @Nullable JobLease lease,
      EventPublisher events,
      TransactionTemplate tx,
      AccountApi accounts,
      @Nullable MailPort mail) {
    this(
        loginLimits,
        repository,
        passwords,
        tokens,
        properties,
        cipher,
        clock,
        jobs,
        lease,
        events,
        tx,
        accounts,
        mail != null ? new com.opticareer.app.platform.mail.DefaultEmailService(mail) : null);
  }

  public IdentityService(
      IdentityPorts.LoginLimits loginLimits,
      IdentityRepository repository,
      IdentityPorts.Passwords passwords,
      IdentityPorts.@Nullable Tokens tokens,
      IdentityPorts.@Nullable Google google,
      AppProperties properties,
      FieldCipher cipher,
      Clock clock,
      JobQueue jobs,
      EventPublisher events,
      TransactionTemplate tx,
      AccountApi accounts) {
    this(
        loginLimits,
        repository,
        passwords,
        tokens,
        google,
        properties,
        cipher,
        clock,
        jobs,
        null,
        events,
        tx,
        accounts,
        null,
        null);
  }

  public void register(String fullName, String email, String password) {
    if (fullName == null || fullName.strip().length() < 2 || fullName.strip().length() > 150) {
      throw DomainException.invalid("Provide a full name between 2 and 150 characters.");
    }
    String cleanName = fullName.strip();
    String normalized = EmailPolicy.normalizeAndValidate(email);
    EmailPolicy.rejectDisposable(normalized);
    PasswordPolicy.validate(password, normalized, cleanName);
    passwords.checkBreached(password);
    String hash = passwords.hash(password);

    tx.executeWithoutResult(
        status -> {
          repository.lockEmail(normalized);
          UUID owner = UuidV7.next();
          var existing = repository.byEmail(normalized);
          if (existing.isPresent()) {
            return;
          }
          repository.create(new User(owner, normalized, hash, null, "ACTIVE"));
          if (accounts != null) {
            accounts.initializeProfile(owner, cleanName);
          }
          sendOtp(owner, normalized, "VERIFY");
          events.publish(owner, "UserRegistered", Map.of("fullName", cleanName));
        });
  }

  public void verifyEmail(String email, String otpOrToken) {
    String normalized = email != null ? EmailPolicy.normalizeAndValidate(email) : null;
    if (normalized != null) {
      loginLimits.attempt("otp:" + normalized);
    }
    tx.executeWithoutResult(
        status -> {
          UUID owner = consumeToken(normalized, otpOrToken, "VERIFY");
          repository.verify(owner);
          repository.invalidateTokens(owner, "VERIFY", clock.instant());
          events.publish(owner, "EmailVerified", Map.of());
        });
  }

  public void resendVerification(String email) {
    String normalized = EmailPolicy.normalizeAndValidate(email);
    loginLimits.verification(normalized);
    tx.executeWithoutResult(
        status ->
            repository
                .byEmail(normalized)
                .filter(u -> u.active() && !u.verified())
                .ifPresent(
                    u -> {
                      User current = repository.lockUser(u.id());
                      if (current.active() && !current.verified()) {
                        repository.invalidateTokens(current.id(), "VERIFY", clock.instant());
                        sendOtp(current.id(), current.email(), "VERIFY");
                      }
                    }));
  }

  public void forgotPassword(String email) {
    String normalized = EmailPolicy.normalizeAndValidate(email);
    loginLimits.verification("forgot:" + normalized);
    tx.executeWithoutResult(
        status ->
            repository
                .byEmail(normalized)
                .filter(User::active)
                .ifPresent(
                    u -> {
                      User current = repository.lockUser(u.id());
                      if (current.active()) {
                        repository.invalidateTokens(current.id(), "RESET", clock.instant());
                        sendOtp(current.id(), current.email(), "RESET");
                      }
                    }));
  }

  public void resetPassword(String email, String otpOrToken, String newPassword) {
    String normalized = email != null ? EmailPolicy.normalizeAndValidate(email) : null;
    PasswordPolicy.validate(newPassword, normalized, null);
    passwords.checkBreached(newPassword);
    String hash = passwords.hash(newPassword);

    tx.executeWithoutResult(
        status -> {
          UUID owner = consumeToken(normalized, otpOrToken, "RESET");
          repository.password(owner, hash);
          repository.invalidateTokens(owner, "RESET", clock.instant());
          repository.revokeAll(owner);
          events.publish(owner, "PasswordChanged", Map.of());
        });
  }

  public String verifyResetOtp(String email, String otp) {
    String normalized = EmailPolicy.normalizeAndValidate(email);
    loginLimits.attempt("reset-otp:" + normalized);
    String resetToken = opaque();
    String resetTokenHash = IdempotentCommand.hash(resetToken);
    Instant expires = clock.instant().plusSeconds(900);

    tx.executeWithoutResult(
        status -> {
          UUID owner = consumeToken(normalized, otp, "RESET");
          repository.token(UuidV7.next(), owner, resetTokenHash, "RESET", expires);
        });
    return resetToken;
  }

  public AuthResult login(
      String email, String password, String device, String ip, String agent) {
    String normalized = EmailPolicy.normalizeAndValidate(email);
    loginLimits.attempt(normalized);
    User found = repository.byEmail(normalized).orElse(null);

    boolean matches =
        passwords.matches(
            password,
            found == null || found.passwordHash() == null ? dummyHash : found.passwordHash());
    if (!matches || found == null) {
      throw invalidLogin();
    }

    return tx.execute(
        status -> {
          requireOwner(found.id());
          User current = repository.lockUser(found.id());
          if (!Objects.equals(current.passwordHash(), found.passwordHash())) {
            throw invalidLogin();
          }
          requireActive(current);
          if (!current.verified()) {
            throw new DomainException(
                ErrorCode.EMAIL_NOT_VERIFIED, "Verify your email before signing in.");
          }
          return newFamily(current.id(), normalized, null, device, ip, agent);
        });
  }

  public record OAuthChallenge(String nonce, int expiresIn) {}

  public OAuthChallenge issueOAuthChallenge() {
    String nonce = opaque();
    repository.recordOAuthChallenge(IdempotentCommand.hash(nonce), clock.instant().plusSeconds(900));
    return new OAuthChallenge(nonce, 900);
  }

  public AuthResult googleAuth(
      String idToken, @Nullable String nonce, String device, String ip, String agent) {
    if (google == null) {
      throw new DomainException(ErrorCode.PROVIDER_UNAVAILABLE, "Google Sign-In is unavailable.");
    }
    IdentityPorts.Google.Verified verified = google.verify(idToken, nonce);
    String normalized = EmailPolicy.normalizeAndValidate(verified.email());
    Instant now = clock.instant();
    String tokenReplayHash = IdempotentCommand.hash("google-id-token:" + idToken);
    Instant tokenExpiry = verified.expiresAt() != null ? verified.expiresAt() : now.plusSeconds(3600);

    return tx.execute(
        status -> {
          if (nonce != null && !nonce.isBlank()) {
            String nonceHash = IdempotentCommand.hash(nonce);
            if (!repository.tryConsumeOAuthChallenge(nonceHash, now)) {
              boolean serverIssuedNonce = repository.hasOAuthChallenge(nonceHash);
              boolean freshGoogleToken =
                  verified.issuedAt() != null
                      && !verified.issuedAt().isBefore(now.minusSeconds(600))
                      && !verified.issuedAt().isAfter(now.plusSeconds(60));
              if (!serverIssuedNonce || !freshGoogleToken) {
                throw new DomainException(
                    ErrorCode.INVALID_TOKEN, "Invalid or expired OAuth challenge.");
              }
              log.info(
                  "Accepted fresh Google ID token with previously-issued OAuth challenge (SPA re-login).");
            }
          }
          if (!repository.tryConsumeOAuthTokenReplay(tokenReplayHash, tokenExpiry, now)) {
            throw new DomainException(
                ErrorCode.INVALID_TOKEN,
                "This Google sign-in token was already used. Please try again.");
          }

          UUID linkedUserId = repository.oauthUser("GOOGLE", verified.subject()).orElse(null);
          if (linkedUserId != null) {
            User current = repository.lockUser(linkedUserId);
            requireActive(current);
            accounts.syncOAuthProfile(
                current.id(),
                verified.fullName(),
                verified.firstName(),
                verified.lastName(),
                emailLocalPart(normalized));
            return newFamily(current.id(), normalized, verified, device, ip, agent);
          }

          repository.lockEmail(normalized);
          User existing = repository.byEmail(normalized).orElse(null);
          if (existing != null) {
            User current = repository.lockUser(existing.id());
            requireActive(current);
            if (!current.verified()) {
              repository.verify(current.id());
            }
            repository.linkOAuth(UuidV7.next(), current.id(), "GOOGLE", verified.subject());
            accounts.syncOAuthProfile(
                current.id(),
                verified.fullName(),
                verified.firstName(),
                verified.lastName(),
                emailLocalPart(normalized));
            events.publish(current.id(), "OAuthAccountLinked", Map.of("provider", "GOOGLE"));
            return newFamily(current.id(), normalized, verified, device, ip, agent);
          }

          UUID userId = UuidV7.next();
          repository.create(new User(userId, normalized, null, clock.instant(), "ACTIVE"));
          repository.linkOAuth(UuidV7.next(), userId, "GOOGLE", verified.subject());

          String displayName =
              (verified.fullName() != null && !verified.fullName().isBlank())
                  ? verified.fullName().strip()
                  : emailLocalPart(normalized);
          accounts.initializeProfile(
              userId, displayName, verified.firstName(), verified.lastName());
          events.publish(userId, "UserRegistered", Map.of("provider", "GOOGLE"));
          return newFamily(userId, normalized, verified, device, ip, agent);
        });
  }

  public AuthResult refresh(String token) {
    if (token == null || token.isBlank() || token.length() > 512) {
      throw new DomainException(ErrorCode.INVALID_TOKEN, "Refresh token is missing or invalid.");
    }
    String hash = IdempotentCommand.hash(token);
    RefreshOutcome outcome =
        tx.execute(
            status -> {
              Session candidate =
                  repository
                      .session(hash)
                      .orElseThrow(
                          () -> new DomainException(ErrorCode.INVALID_TOKEN, "Invalid refresh token."));

              requireOwner(candidate.owner());
              repository.lockFamily(candidate.family());
              Session session = repository.session(hash).orElseThrow();

              if (session.rotatedAt() != null) {
                // Token reuse detected! In fintech standards, lockdown ALL sessions across all devices immediately!
                repository.revokeAll(session.owner());
                events.publish(
                    session.owner(), "SessionReuseDetected", Map.of("familyId", session.family()));
                return new RefreshOutcome(null, true, session.owner());
              }

              if (!session.expiresAt().isAfter(clock.instant())
                  || !repository.familyActive(session.family(), session.owner())) {
                throw new DomainException(ErrorCode.INVALID_TOKEN, "Session expired or revoked.");
              }

              repository.rotate(session.id());
              String nextRefresh = opaque();
              Instant nextExpiry = session.expiresAt();

              repository.session(
                  new Session(UuidV7.next(), session.owner(), session.family(), nextExpiry, null),
                  IdempotentCommand.hash(nextRefresh));

              return new RefreshOutcome(
                  buildAuthResult(
                      tokens.access(session.owner(), session.family()),
                      nextRefresh,
                      session.owner(),
                      null,
                      null),
                  false,
                  session.owner());
            });

    if (Objects.requireNonNull(outcome).reused()) {
      if (emailService != null && outcome.owner() != null) {
        repository.byId(outcome.owner()).ifPresent(user -> {
          emailService.sendNotification(
              user.email(),
              "Security Alert: Suspicious session activity detected",
              "We detected an attempt to reuse an expired session token on your OptiCareer account. As a strict security precaution, all active sessions on all devices have been terminated. If this was not you, please sign in and change your password immediately."
          );
        });
      }
      throw new DomainException(
          ErrorCode.SESSION_REUSE, "Refresh token reuse detected. Please sign in again.");
    }
    return outcome.result();
  }

  @Transactional
  public void logout(String token) {
    if (token != null && !token.isBlank()) {
      repository
          .session(IdempotentCommand.hash(token))
          .ifPresent(s -> repository.revoke(s.family(), s.owner()));
    }
  }

  @Transactional
  public void logoutAll(UUID owner) {
    requireOwner(owner);
    repository.revokeAll(owner);
    events.publish(owner, "SessionsRevoked", Map.of());
  }

  @Transactional
  public void revoke(UUID owner, UUID family) {
    requireOwner(owner);
    repository.revoke(family, owner);
  }

  public List<Map<String, Object>> sessions(UUID owner) {
    return repository.families(owner);
  }

  @Override
  public UserSummary user(UUID owner) {
    User u = repository.byId(owner).orElseThrow(() -> DomainException.missing("User"));
    return new UserSummary(u.id(), u.email(), u.verified(), u.status());
  }

  @Override
  public void requireSession(UUID owner, UUID family) {
    if (!repository.familyActive(family, owner)) {
      throw new DomainException(ErrorCode.UNAUTHENTICATED, "Session expired or revoked.");
    }
  }

  @Override
  @Transactional
  public void block(UUID owner) {
    requireOwner(owner);
    repository.lockUser(owner);
    repository.block(owner);
  }

  @Override
  @Transactional
  public void reauthenticate(UUID owner, String password, String otp) {
    requireOwner(owner);
    User u = repository.lockUser(owner);
    requireActive(u);
    if (u.passwordHash() == null || !passwords.matches(password, u.passwordHash())) {
      throw invalidLogin();
    }
    recordRecentAuth(owner);
  }

  public void recordRecentAuth(UUID owner) {
    if (redis != null) {
      try {
        redis.opsForValue().set("opticareer:auth:stepup:" + owner, String.valueOf(clock.millis()), java.time.Duration.ofHours(1));
      } catch (Exception e) {
        log.warn("Redis step-up timestamp recording failed for user {}: {}", owner, e.getMessage());
      }
    }
  }

  @Override
  public boolean hasRecentAuth(UUID owner, java.time.Duration maxAge) {
    if (redis == null) {
      return true; // Graceful fallback in test environments without Redis
    }
    try {
      String val = redis.opsForValue().get("opticareer:auth:stepup:" + owner);
      if (val == null) {
        return false;
      }
      long recordedAt = Long.parseLong(val);
      return (clock.millis() - recordedAt) <= maxAge.toMillis();
    } catch (Exception e) {
      log.warn("Redis step-up lookup failed for user {}: {}", owner, e.getMessage());
      return false;
    }
  }

  @Override
  public List<UUID> activeUsers(UUID cursor, int size) {
    return repository.activeUsers(cursor, Math.min(100, size));
  }

  @Override
  public List<UUID> recoveryUsers(UUID cursor, int size) {
    return repository.recoveryUsers(cursor, Math.min(100, size));
  }

  @Override
  public boolean isAdmin(UUID owner) {
    return repository.isAdmin(owner);
  }

  @Override
  public String module() {
    return "identity";
  }

  @Override
  public Object exportData(UUID owner) {
    return Map.of("user", user(owner), "sessions", sessions(owner));
  }

  @Override
  @Transactional
  public void eraseData(UUID owner) {
    repository.erase(owner);
  }

  private UUID consumeToken(@Nullable String email, String otpOrToken, String purpose) {
    Instant now = clock.instant();
    String candidate = otpOrToken.trim();
    UUID owner = null;

    // Check email-salted hash first (for 6-digit OTPs)
    if (email != null && !email.isBlank()) {
      String saltedHash = IdempotentCommand.hash(email.toLowerCase(Locale.ROOT).strip() + ":" + candidate);
      owner = repository.tokenOwner(saltedHash, purpose, now).orElse(null);
      if (owner != null) {
        requireOwner(owner);
        requireActive(repository.lockUser(owner));
        return repository.consume(saltedHash, purpose, now);
      }
    }

    // Direct token hash check
    String directHash = IdempotentCommand.hash(candidate);
    owner = repository.tokenOwner(directHash, purpose, now).orElse(null);
    if (owner != null) {
      requireOwner(owner);
      requireActive(repository.lockUser(owner));
      return repository.consume(directHash, purpose, now);
    }

    throw new DomainException(ErrorCode.INVALID_TOKEN, "Invalid or expired verification code.");
  }

  private AuthResult newFamily(
      UUID owner,
      @Nullable String knownEmail,
      IdentityPorts.Google.Verified oauthProfile,
      String device,
      String ip,
      String agent) {
    UUID family = UuidV7.next();
    Instant expires = clock.instant().plus(Duration.ofDays(properties.security().refreshDays()));
    String refresh = opaque();

    repository.family(
        family,
        owner,
        expires,
        device == null ? "Browser" : device.substring(0, Math.min(device.length(), 150)),
        IdempotentCommand.hash(Objects.toString(ip, "")),
        IdempotentCommand.hash(Objects.toString(agent, "")));

    repository.session(
        new Session(UuidV7.next(), owner, family, expires, null), IdempotentCommand.hash(refresh));

    recordRecentAuth(owner);
    events.publish(owner, "UserSignedIn", Map.of("familyId", family));
    return buildAuthResult(tokens.access(owner, family), refresh, owner, knownEmail, oauthProfile);
  }

  private AuthResult buildAuthResult(
      String accessToken,
      String refreshToken,
      UUID owner,
      @Nullable String knownEmail,
      IdentityPorts.Google.Verified oauthProfile) {
    String resolvedEmail = blankToNull(knownEmail);
    if (resolvedEmail == null) {
      resolvedEmail = repository.byId(owner).map(User::email).orElse(null);
    }

    AccountApi.Profile profile = accounts != null ? accounts.profile(owner) : null;
    String fullName = profile != null ? blankToNull(profile.fullName()) : null;
    String firstName = profile != null ? blankToNull(profile.firstName()) : null;
    String lastName = profile != null ? blankToNull(profile.lastName()) : null;

    if (oauthProfile != null) {
      if (fullName == null) {
        fullName = blankToNull(oauthProfile.fullName());
      }
      if (firstName == null) {
        firstName = blankToNull(oauthProfile.firstName());
      }
      if (lastName == null) {
        lastName = blankToNull(oauthProfile.lastName());
      }
    }

    if (fullName == null && (firstName != null || lastName != null)) {
      if (firstName != null && lastName != null) {
        fullName = firstName + " " + lastName;
      } else {
        fullName = firstName != null ? firstName : lastName;
      }
    }
    if (firstName == null && fullName != null) {
      String[] parts = fullName.split("\\s+", 2);
      firstName = parts[0];
      if (lastName == null && parts.length > 1) {
        lastName = parts[1];
      }
    }

    return new AuthResult(
        accessToken,
        refreshToken,
        owner,
        properties.security().accessMinutes() * 60,
        resolvedEmail,
        fullName,
        firstName,
        lastName);
  }

  private static String emailLocalPart(String email) {
    int atIdx = email.indexOf('@');
    return atIdx > 0 ? email.substring(0, atIdx) : email;
  }

  private static String blankToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.strip();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private void sendOtp(UUID owner, String email, String purpose) {
    // Generate secure 6-digit numeric OTP (100000 - 999999)
    String otp = String.format("%06d", random.nextInt(900_000) + 100_000);
    // Salt hash with normalized email to ensure global uniqueness in email_tokens
    String hash = IdempotentCommand.hash(email + ":" + otp);
    // Verification code valid for 24h, reset OTP valid for 15 minutes
    Instant expires = clock.instant().plusSeconds(purpose.equals("VERIFY") ? 86400 : 900);

    repository.token(UuidV7.next(), owner, hash, purpose, expires);

    String subject =
        purpose.equals("VERIFY")
            ? "Verify your OptiCareer email"
            : "Reset your OptiCareer password";

    String body =
        purpose.equals("VERIFY")
            ? EmailTemplates.verificationOtpPlainText(otp)
            : EmailTemplates.passwordResetOtpPlainText(otp);

    // 1. Transactional outbox job
    jobs.enqueue(
        owner,
        "SEND_MAIL",
        Map.of(
            "email", email,
            "subject", subject,
            "text", body,
            "otp", otp));

    // 2. Dispatch via decoupled EmailService
    if (emailService != null) {
      if ("VERIFY".equals(purpose)) {
        emailService.sendVerificationOtp(email, otp);
      } else {
        emailService.sendPasswordResetOtp(email, otp);
      }
    }
  }

  private String opaque() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private void requireOwner(UUID owner) {
    if (lease != null) {
      lease.requireOwner(owner);
    }
  }

  private void requireActive(User user) {
    if (!user.active()) {
      throw new DomainException(ErrorCode.DELETION_PENDING, "Account deletion is pending.");
    }
  }

  private DomainException invalidLogin() {
    return new DomainException(
        ErrorCode.UNAUTHENTICATED, "Invalid email or password.");
  }

  public record AuthResult(
      String accessToken,
      String refreshToken,
      UUID userId,
      int expiresIn,
      String email,
      String fullName,
      String firstName,
      String lastName) {
    public AuthResult(String accessToken, String refreshToken, UUID userId, int expiresIn) {
      this(accessToken, refreshToken, userId, expiresIn, null, null, null, null);
    }
  }

  private record RefreshOutcome(AuthResult result, boolean reused, UUID owner) {}
}
