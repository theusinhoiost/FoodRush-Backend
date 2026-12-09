package com.foodrush.api.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Tracks revoked/rotated JWT refresh tokens using Redis (with automatic in-memory fallback when
 * Redis is unavailable, such as in local H2 tests).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenRevocationService {

  private static final String REDIS_KEY_PREFIX = "auth:revoked-refresh:";
  private static final long DEFAULT_TTL_MILLIS = Duration.ofDays(7).toMillis();
  private static final long MIN_TTL_MILLIS = Duration.ofMinutes(1).toMillis();

  private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
  private final JwtTokenProvider jwtTokenProvider;
  private final ConcurrentHashMap<String, Instant> inMemoryRevoked = new ConcurrentHashMap<>();

  public void revoke(String refreshToken) {
    if (refreshToken == null || refreshToken.isBlank()) {
      return;
    }

    String tokenKey = resolveTokenKey(refreshToken);
    long remainingMillis = jwtTokenProvider.getRemainingValidityMillis(refreshToken);
    long ttlMillis = remainingMillis > 0 ? Math.max(remainingMillis, MIN_TTL_MILLIS) : DEFAULT_TTL_MILLIS;

    StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
    if (redis != null) {
      try {
        redis.opsForValue().set(REDIS_KEY_PREFIX + tokenKey, "1", Duration.ofMillis(ttlMillis));
        return;
      } catch (Exception ex) {
        log.debug("Redis unavailable while revoking refresh token; using in-memory fallback: {}", ex.getMessage());
      }
    }

    cleanupExpiredInMemory();
    inMemoryRevoked.put(tokenKey, Instant.now().plusMillis(ttlMillis));
  }

  public boolean isRevoked(String refreshToken) {
    if (refreshToken == null || refreshToken.isBlank()) {
      return true;
    }

    String tokenKey = resolveTokenKey(refreshToken);
    StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
    if (redis != null) {
      try {
        Boolean exists = redis.hasKey(REDIS_KEY_PREFIX + tokenKey);
        if (Boolean.TRUE.equals(exists)) {
          return true;
        }
      } catch (Exception ex) {
        log.debug("Redis unavailable while checking refresh token revocation; falling back to memory: {}", ex.getMessage());
      }
    }

    Instant expiresAt = inMemoryRevoked.get(tokenKey);
    if (expiresAt == null) {
      return false;
    }
    if (expiresAt.isBefore(Instant.now())) {
      inMemoryRevoked.remove(tokenKey);
      return false;
    }
    return true;
  }

  private String resolveTokenKey(String token) {
    String jti = jwtTokenProvider.getTokenId(token);
    if (jti != null && !jti.isBlank()) {
      return jti;
    }
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      return Integer.toHexString(token.hashCode());
    }
  }

  private void cleanupExpiredInMemory() {
    if (inMemoryRevoked.size() > 1000) {
      Instant now = Instant.now();
      inMemoryRevoked.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
    }
  }
}
