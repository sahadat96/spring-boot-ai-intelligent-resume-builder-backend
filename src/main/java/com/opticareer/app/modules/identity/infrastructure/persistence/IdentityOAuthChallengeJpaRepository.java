package com.opticareer.app.modules.identity.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdentityOAuthChallengeJpaRepository
    extends JpaRepository<IdentityOAuthChallengeEntity, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from IdentityOAuthChallengeEntity c where c.tokenHash = :hash")
  Optional<IdentityOAuthChallengeEntity> lock(@Param("hash") String hash);

  @Modifying
  @Query(
      value =
          "insert into identity.oauth_challenges (token_hash, expires_at, consumed_at, created_at) "
              + "values (:hash, :expiresAt, :now, :now) on conflict (token_hash) do nothing",
      nativeQuery = true)
  int insertConsumedIfAbsent(
      @Param("hash") String hash,
      @Param("expiresAt") Instant expiresAt,
      @Param("now") Instant now);
}
