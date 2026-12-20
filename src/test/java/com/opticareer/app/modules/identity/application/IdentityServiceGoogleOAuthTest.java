package com.opticareer.app.modules.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.identity.domain.IdentityRepository;
import com.opticareer.app.modules.identity.domain.User;
import com.opticareer.app.platform.config.AppProperties;
import com.opticareer.app.platform.crypto.FieldCipher;
import com.opticareer.app.platform.idempotency.IdempotentCommand;
import com.opticareer.app.platform.jobs.JobQueue;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import com.opticareer.app.shared.event.EventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class IdentityServiceGoogleOAuthTest {

  private IdentityRepository repository;
  private IdentityPorts.Google google;
  private AccountApi accounts;
  private EventPublisher events;
  private IdentityService service;
  private final Instant now = Instant.parse("2026-11-25T07:00:00Z");

  @BeforeEach
  void setUp() {
    repository = mock(IdentityRepository.class);
    IdentityPorts.LoginLimits loginLimits = mock(IdentityPorts.LoginLimits.class);
    IdentityPorts.Passwords passwords = mock(IdentityPorts.Passwords.class);
    when(passwords.hash(anyString())).thenReturn("dummy-hash");

    IdentityPorts.Tokens tokens = mock(IdentityPorts.Tokens.class);
    when(tokens.access(any(), any())).thenReturn("jwt-access-token");

    google = mock(IdentityPorts.Google.class);
    accounts = mock(AccountApi.class);
    events = mock(EventPublisher.class);

    TransactionTemplate tx = mock(TransactionTemplate.class);
    when(tx.execute(any()))
        .thenAnswer(
            inv -> {
              TransactionCallback<?> cb = inv.getArgument(0);
              return cb.doInTransaction(mock(TransactionStatus.class));
            });

    AppProperties props = mock(AppProperties.class);
    AppProperties.Security sec = mock(AppProperties.Security.class);
    when(props.security()).thenReturn(sec);
    when(sec.refreshDays()).thenReturn(14);
    when(sec.accessMinutes()).thenReturn(10);
    when(sec.googleClientId()).thenReturn("client-id");

    when(repository.tryConsumeOAuthChallenge(anyString(), any())).thenReturn(true);
    when(repository.tryConsumeOAuthTokenReplay(anyString(), any(), any())).thenReturn(true);

    service =
        new IdentityService(
            loginLimits,
            repository,
            passwords,
            tokens,
            google,
            props,
            mock(FieldCipher.class),
            Clock.fixed(now, ZoneOffset.UTC),
            mock(JobQueue.class),
            events,
            tx,
            accounts);
  }

  @Test
  @DisplayName("First-time Google Sign-Up creates verified passwordless user, links OAuth, and provisions profile")
  void googleSignUpNewUser() {
    when(google.verify("id-tok", "nonce-123"))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-new", "NewUser@Gmail.com", "Sahadat Hossain", "Sahadat", "Hossain"));
    when(repository.oauthUser("GOOGLE", "sub-new")).thenReturn(Optional.empty());
    when(repository.byEmail("newuser@gmail.com")).thenReturn(Optional.empty());

    IdentityService.AuthResult result =
        service.googleAuth("id-tok", "nonce-123", "Chrome on Linux", "127.0.0.1", "Mozilla/5.0");

    assertThat(result.accessToken()).isEqualTo("jwt-access-token");
    assertThat(result.refreshToken()).isNotBlank();
    assertThat(result.email()).isEqualTo("newuser@gmail.com");
    assertThat(result.fullName()).isEqualTo("Sahadat Hossain");
    assertThat(result.firstName()).isEqualTo("Sahadat");
    assertThat(result.lastName()).isEqualTo("Hossain");
    verify(repository).tryConsumeOAuthChallenge(IdempotentCommand.hash("nonce-123"), now);
    verify(repository).tryConsumeOAuthTokenReplay(
        eq(IdempotentCommand.hash("google-id-token:id-tok")), any(), eq(now));
    verify(repository).create(argThat(u -> u.email().equals("newuser@gmail.com") && u.passwordHash() == null && u.verified()));
    verify(repository).linkOAuth(any(), eq(result.userId()), eq("GOOGLE"), eq("sub-new"));
    verify(accounts).initializeProfile(result.userId(), "Sahadat Hossain", "Sahadat", "Hossain");
    verify(events).publish(eq(result.userId()), eq("UserRegistered"), anyMap());
  }

  @Test
  @DisplayName("Returning Google user signs in and syncs Google profile name without resetting full profile")
  void googleSignInReturningUser() {
    UUID existingId = UUID.randomUUID();
    User user = new User(existingId, "returning@gmail.com", null, now, "ACTIVE");

    when(google.verify("id-tok", null))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-ret", "returning@gmail.com", "Sahadat Hossain", "Sahadat", "Hossain"));
    when(repository.oauthUser("GOOGLE", "sub-ret")).thenReturn(Optional.of(existingId));
    when(repository.lockUser(existingId)).thenReturn(user);

    IdentityService.AuthResult result =
        service.googleAuth("id-tok", null, "Chrome on macOS", "127.0.0.1", "Mozilla/5.0");

    assertThat(result.userId()).isEqualTo(existingId);
    assertThat(result.fullName()).isEqualTo("Sahadat Hossain");
    assertThat(result.firstName()).isEqualTo("Sahadat");
    assertThat(result.lastName()).isEqualTo("Hossain");
    verify(repository, never()).create(any());
    verify(accounts, never()).initializeProfile(any(), any());
    verify(accounts, never()).initializeProfile(any(), any(), any(), any());
    verify(accounts).syncOAuthProfile(existingId, "Sahadat Hossain", "Sahadat", "Hossain", "returning");
  }

  @Test
  @DisplayName("Existing email/password user links Google OAuth safely and syncs profile name")
  void googleLinksExistingEmailUser() {
    UUID existingId = UUID.randomUUID();
    User existing = new User(existingId, "existing@gmail.com", "argon2-hash", now, "ACTIVE");

    when(google.verify("id-tok", null))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-link", "existing@gmail.com", "Sahadat Hossain", "Sahadat", "Hossain"));
    when(repository.oauthUser("GOOGLE", "sub-link")).thenReturn(Optional.empty());
    when(repository.byEmail("existing@gmail.com")).thenReturn(Optional.of(existing));
    when(repository.lockUser(existingId)).thenReturn(existing);

    IdentityService.AuthResult result =
        service.googleAuth("id-tok", null, "Safari on iOS", "127.0.0.1", "Mozilla/5.0");

    assertThat(result.userId()).isEqualTo(existingId);
    assertThat(result.fullName()).isEqualTo("Sahadat Hossain");
    assertThat(result.firstName()).isEqualTo("Sahadat");
    verify(repository, never()).create(any());
    verify(repository).linkOAuth(any(), eq(existingId), eq("GOOGLE"), eq("sub-link"));
    verify(accounts).syncOAuthProfile(existingId, "Sahadat Hossain", "Sahadat", "Hossain", "existing");
    verify(events).publish(eq(existingId), eq("OAuthAccountLinked"), anyMap());
  }

  @Test
  @DisplayName("issueOAuthChallenge stores challenge with 15-minute TTL")
  void issueOAuthChallengeUsesFifteenMinuteTtl() {
    var challenge = service.issueOAuthChallenge();

    assertThat(challenge.nonce()).isNotBlank();
    assertThat(challenge.expiresIn()).isEqualTo(900);
    verify(repository).recordOAuthChallenge(IdempotentCommand.hash(challenge.nonce()), now.plusSeconds(900));
  }

  @Test
  @DisplayName("Re-login after logout with reused server-issued nonce and fresh Google ID token succeeds")
  void googleReLoginWithReusedServerIssuedNonceAndFreshTokenSucceeds() {
    UUID existingId = UUID.randomUUID();
    User user = new User(existingId, "returning@gmail.com", null, now, "ACTIVE");
    String reusedNonceHash = IdempotentCommand.hash("old-nonce-after-logout");

    when(google.verify("fresh-id-tok", "old-nonce-after-logout"))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-ret",
                "returning@gmail.com",
                "Sahadat Hossain",
                "Sahadat",
                "Hossain",
                now.minusSeconds(15),
                now.plusSeconds(3585)));
    when(repository.tryConsumeOAuthChallenge(reusedNonceHash, now)).thenReturn(false);
    when(repository.hasOAuthChallenge(reusedNonceHash)).thenReturn(true);
    when(repository.tryConsumeOAuthTokenReplay(
            eq(IdempotentCommand.hash("google-id-token:fresh-id-tok")), any(), eq(now)))
        .thenReturn(true);
    when(repository.oauthUser("GOOGLE", "sub-ret")).thenReturn(Optional.of(existingId));
    when(repository.lockUser(existingId)).thenReturn(user);

    IdentityService.AuthResult result =
        service.googleAuth("fresh-id-tok", "old-nonce-after-logout", "Chrome on Linux", "127.0.0.1", "Mozilla/5.0");

    assertThat(result.userId()).isEqualTo(existingId);
    assertThat(result.accessToken()).isEqualTo("jwt-access-token");
  }

  @Test
  @DisplayName("Replaying an identical Google ID token is rejected with INVALID_TOKEN")
  void googleReplayOfSameIdTokenIsRejected() {
    when(google.verify("replayed-tok", "old-nonce"))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-ret",
                "returning@gmail.com",
                "Sahadat Hossain",
                "Sahadat",
                "Hossain",
                now.minusSeconds(10),
                now.plusSeconds(3590)));
    when(repository.tryConsumeOAuthChallenge(IdempotentCommand.hash("old-nonce"), now)).thenReturn(false);
    when(repository.hasOAuthChallenge(IdempotentCommand.hash("old-nonce"))).thenReturn(true);
    when(repository.tryConsumeOAuthTokenReplay(
            eq(IdempotentCommand.hash("google-id-token:replayed-tok")), any(), eq(now)))
        .thenReturn(false);

    assertThatThrownBy(
            () -> service.googleAuth("replayed-tok", "old-nonce", "Chrome", "127.0.0.1", "Mozilla/5.0"))
        .isInstanceOf(DomainException.class)
        .matches(e -> ((DomainException) e).code() == ErrorCode.INVALID_TOKEN);
  }

  @Test
  @DisplayName("Forged unknown nonce is rejected with INVALID_TOKEN")
  void googleForgedNonceIsRejected() {
    when(google.verify("tok", "forged-nonce"))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-ret",
                "returning@gmail.com",
                "Sahadat Hossain",
                "Sahadat",
                "Hossain",
                now.minusSeconds(5),
                now.plusSeconds(3595)));
    when(repository.tryConsumeOAuthChallenge(IdempotentCommand.hash("forged-nonce"), now)).thenReturn(false);
    when(repository.hasOAuthChallenge(IdempotentCommand.hash("forged-nonce"))).thenReturn(false);

    assertThatThrownBy(
            () -> service.googleAuth("tok", "forged-nonce", "Chrome", "127.0.0.1", "Mozilla/5.0"))
        .isInstanceOf(DomainException.class)
        .matches(e -> ((DomainException) e).code() == ErrorCode.INVALID_TOKEN)
        .hasMessageContaining("Invalid or expired OAuth challenge.");
  }

  @Test
  @DisplayName("Reused nonce with stale Google ID token (issued > 10 minutes ago) is rejected")
  void googleReusedNonceWithStaleTokenIsRejected() {
    when(google.verify("stale-tok", "old-nonce"))
        .thenReturn(
            new IdentityPorts.Google.Verified(
                "sub-ret",
                "returning@gmail.com",
                "Sahadat Hossain",
                "Sahadat",
                "Hossain",
                now.minusSeconds(700),
                now.plusSeconds(2900)));
    when(repository.tryConsumeOAuthChallenge(IdempotentCommand.hash("old-nonce"), now)).thenReturn(false);
    when(repository.hasOAuthChallenge(IdempotentCommand.hash("old-nonce"))).thenReturn(true);

    assertThatThrownBy(
            () -> service.googleAuth("stale-tok", "old-nonce", "Chrome", "127.0.0.1", "Mozilla/5.0"))
        .isInstanceOf(DomainException.class)
        .matches(e -> ((DomainException) e).code() == ErrorCode.INVALID_TOKEN)
        .hasMessageContaining("Invalid or expired OAuth challenge.");
  }
}
