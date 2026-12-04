package com.foodrush.api.security;

import jakarta.annotation.PostConstruct;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Reversible authenticated encryption (AES-256-GCM) and deterministic blind-index hashing (HMAC-SHA256)
 * for sensitive database columns (Mercado Pago OAuth tokens and user CPF).
 */
@Slf4j
@Service
public class DataEncryptionService {

  public static final String CIPHER_PREFIX = "enc:v1:";
  private static final String AES_GCM_ALGO = "AES/GCM/NoPadding";
  private static final int GCM_IV_LENGTH_BYTES = 12;
  private static final int GCM_TAG_LENGTH_BITS = 128;

  private final SecureRandom secureRandom = new SecureRandom();
  private final SecretKey aesKey;
  private final SecretKey fallbackAesKey;
  private final SecretKey hmacKey;

  public DataEncryptionService(
      @Value("${security.encryption.key:}") String encryptionKey,
      @Value("${jwt.secret:fallback-dev-encryption-key-foodrush-2026}") String jwtSecretFallback
  ) {
    boolean hasDedicatedKey = encryptionKey != null && !encryptionKey.isBlank();
    String masterSecret = hasDedicatedKey ? encryptionKey : jwtSecretFallback;

    if (!hasDedicatedKey) {
      log.warn("DATA_ENCRYPTION_KEY is not set; deriving column encryption key from JWT_SECRET. "
          + "Configure a dedicated DATA_ENCRYPTION_KEY in production!");
    }

    this.aesKey = deriveKey("foodrush:aes-256-gcm:", masterSecret, "AES");
    this.hmacKey = deriveKey("foodrush:hmac-sha256:", masterSecret, "HmacSHA256");
    this.fallbackAesKey = (hasDedicatedKey
        && jwtSecretFallback != null
        && !jwtSecretFallback.isBlank()
        && !encryptionKey.equals(jwtSecretFallback))
        ? deriveKey("foodrush:aes-256-gcm:", jwtSecretFallback, "AES")
        : null;
  }

  @PostConstruct
  public void registerConverterDelegate() {
    EncryptedStringConverter.setEncryptionService(this);
  }

  public String encrypt(String plaintext) {
    if (plaintext == null || plaintext.isBlank()) {
      return plaintext;
    }
    if (plaintext.startsWith(CIPHER_PREFIX)) {
      return plaintext;
    }

    try {
      byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
      secureRandom.nextBytes(iv);

      Cipher cipher = Cipher.getInstance(AES_GCM_ALGO);
      cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
      byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

      ByteBuffer buffer = ByteBuffer.allocate(iv.length + ciphertext.length);
      buffer.put(iv);
      buffer.put(ciphertext);

      return CIPHER_PREFIX + Base64.getEncoder().encodeToString(buffer.array());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Failed to encrypt sensitive data with AES-256-GCM", e);
    }
  }

  public String decrypt(String storedValue) {
    if (storedValue == null || storedValue.isBlank()) {
      return storedValue;
    }
    // Backwards compatibility for pre-encryption plaintext rows
    if (!storedValue.startsWith(CIPHER_PREFIX)) {
      return storedValue;
    }

    try {
      byte[] decoded = Base64.getDecoder().decode(storedValue.substring(CIPHER_PREFIX.length()));
      if (decoded.length <= GCM_IV_LENGTH_BYTES) {
        throw new IllegalStateException("Corrupted encrypted payload");
      }

      byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
      byte[] ciphertext = new byte[decoded.length - GCM_IV_LENGTH_BYTES];
      System.arraycopy(decoded, 0, iv, 0, GCM_IV_LENGTH_BYTES);
      System.arraycopy(decoded, GCM_IV_LENGTH_BYTES, ciphertext, 0, ciphertext.length);

      try {
        return decryptWithKey(iv, ciphertext, aesKey);
      } catch (GeneralSecurityException primaryEx) {
        if (fallbackAesKey != null) {
          String plaintext = decryptWithKey(iv, ciphertext, fallbackAesKey);
          log.warn("Decrypted sensitive value using JWT_SECRET fallback key; "
              + "it will be transparently rotated to DATA_ENCRYPTION_KEY on write/backfill.");
          return plaintext;
        }
        throw primaryEx;
      }
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalStateException("Failed to decrypt sensitive data with AES-256-GCM", e);
    }
  }

  public boolean needsReEncryption(String storedValue) {
    if (storedValue == null || storedValue.isBlank()) {
      return false;
    }
    if (!storedValue.startsWith(CIPHER_PREFIX)) {
      return true;
    }
    try {
      byte[] decoded = Base64.getDecoder().decode(storedValue.substring(CIPHER_PREFIX.length()));
      if (decoded.length <= GCM_IV_LENGTH_BYTES) {
        return false;
      }
      byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
      byte[] ciphertext = new byte[decoded.length - GCM_IV_LENGTH_BYTES];
      System.arraycopy(decoded, 0, iv, 0, GCM_IV_LENGTH_BYTES);
      System.arraycopy(decoded, GCM_IV_LENGTH_BYTES, ciphertext, 0, ciphertext.length);
      decryptWithKey(iv, ciphertext, aesKey);
      return false;
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      return fallbackAesKey != null;
    }
  }

  private String decryptWithKey(byte[] iv, byte[] ciphertext, SecretKey key)
      throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance(AES_GCM_ALGO);
    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
    byte[] plaintext = cipher.doFinal(ciphertext);
    return new String(plaintext, StandardCharsets.UTF_8);
  }

  public String hashCpf(String rawCpf) {
    if (rawCpf == null || rawCpf.isBlank()) {
      return null;
    }
    String normalized = rawCpf.replaceAll("\\D", "");
    if (normalized.isEmpty()) {
      return null;
    }
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(hmacKey);
      byte[] digest = mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder(digest.length * 2);
      for (byte b : digest) {
        hex.append(String.format("%02x", b));
      }
      return hex.toString();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Failed to compute HMAC-SHA256 blind index", e);
    }
  }

  private SecretKey deriveKey(String domainPrefix, String secret, String algorithm) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] keyBytes = digest.digest((domainPrefix + secret).getBytes(StandardCharsets.UTF_8));
      return new SecretKeySpec(keyBytes, algorithm);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("SHA-256 unavailable for key derivation", e);
    }
  }
}
