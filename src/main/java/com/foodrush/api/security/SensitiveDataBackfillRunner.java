package com.foodrush.api.security;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transparent startup backfill that encrypts legacy plaintext CPF and Mercado Pago OAuth tokens,
 * populates missing cpf_hash blind indexes, rotates rows encrypted with the JWT_SECRET fallback
 * key to the dedicated DATA_ENCRYPTION_KEY, and evicts stale Redis caches on boot.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SensitiveDataBackfillRunner implements ApplicationRunner {

  private static final List<String> STARTUP_EVICT_CACHES = List.of("restaurants", "restaurant_menu", "users");

  private final JdbcTemplate jdbcTemplate;
  private final DataEncryptionService dataEncryptionService;
  private final ObjectProvider<CacheManager> cacheManagerProvider;

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    try {
      int updatedUsers = backfillUsers();
      int updatedRestaurants = backfillRestaurants();

      if (updatedUsers > 0 || updatedRestaurants > 0) {
        log.info("Sensitive data encryption backfill/rotation completed: {} user(s), {} restaurant(s) migrated.",
            updatedUsers, updatedRestaurants);
      }
    } catch (Exception e) {
      log.error("Sensitive data encryption backfill encountered an unexpected error; continuing startup.", e);
    }

    evictStartupCaches();
  }

  private void evictStartupCaches() {
    try {
      CacheManager cacheManager = cacheManagerProvider.getIfAvailable();
      if (cacheManager == null) {
        return;
      }
      for (String cacheName : STARTUP_EVICT_CACHES) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache != null) {
          cache.clear();
        }
      }
      log.info("Evicted startup caches ({}) to ensure fresh post-migration data.", STARTUP_EVICT_CACHES);
    } catch (Exception e) {
      log.warn("Could not evict startup caches (continuing startup): {}", e.getMessage());
    }
  }

  private int backfillUsers() {
    int updated = 0;
    List<Map<String, Object>> rows = jdbcTemplate.queryForList(
        "SELECT id, cpf, cpf_hash FROM users WHERE cpf IS NOT NULL AND cpf <> ''"
    );

    for (Map<String, Object> row : rows) {
      Object id = row.get("id");
      String rawCpf = (String) row.get("cpf");
      String existingHash = (String) row.get("cpf_hash");

      try {
        boolean cpfNeedsReEncrypt = dataEncryptionService.needsReEncryption(rawCpf);
        String plaintextCpf = dataEncryptionService.decrypt(rawCpf);
        String cleanCpf = plaintextCpf.replaceAll("\\D", "");
        String expectedHash = dataEncryptionService.hashCpf(cleanCpf);
        boolean hashNeedsUpdate = expectedHash != null && !expectedHash.equals(existingHash);

        if (cpfNeedsReEncrypt || hashNeedsUpdate) {
          String encryptedCpf = dataEncryptionService.encrypt(cleanCpf);
          jdbcTemplate.update(
              "UPDATE users SET cpf = ?, cpf_hash = ? WHERE id = ?",
              encryptedCpf,
              expectedHash,
              id
          );
          updated++;
        }
      } catch (Exception e) {
        log.error("Failed to backfill/rotate encrypted CPF for user id={}: {}", id, e.getMessage());
      }
    }
    return updated;
  }

  private int backfillRestaurants() {
    int updated = 0;
    List<Map<String, Object>> rows = jdbcTemplate.queryForList(
        "SELECT id, mp_access_token, mp_refresh_token FROM restaurants "
            + "WHERE (mp_access_token IS NOT NULL AND mp_access_token <> '') "
            + "OR (mp_refresh_token IS NOT NULL AND mp_refresh_token <> '')"
    );

    for (Map<String, Object> row : rows) {
      Object id = row.get("id");
      String rawAccess = (String) row.get("mp_access_token");
      String rawRefresh = (String) row.get("mp_refresh_token");

      try {
        boolean accessNeedsReEncrypt = dataEncryptionService.needsReEncryption(rawAccess);
        boolean refreshNeedsReEncrypt = dataEncryptionService.needsReEncryption(rawRefresh);

        if (accessNeedsReEncrypt || refreshNeedsReEncrypt) {
          String newAccess = accessNeedsReEncrypt
              ? dataEncryptionService.encrypt(dataEncryptionService.decrypt(rawAccess))
              : rawAccess;
          String newRefresh = refreshNeedsReEncrypt
              ? dataEncryptionService.encrypt(dataEncryptionService.decrypt(rawRefresh))
              : rawRefresh;

          jdbcTemplate.update(
              "UPDATE restaurants SET mp_access_token = ?, mp_refresh_token = ? WHERE id = ?",
              newAccess,
              newRefresh,
              id
          );
          updated++;
        }
      } catch (Exception e) {
        log.error("Failed to backfill/rotate encrypted Mercado Pago tokens for restaurant id={}: {}",
            id, e.getMessage());
      }
    }
    return updated;
  }
}
