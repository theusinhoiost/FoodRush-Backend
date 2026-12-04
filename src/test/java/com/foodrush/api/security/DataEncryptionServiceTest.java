package com.foodrush.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DataEncryptionServiceTest {

  private DataEncryptionService encryptionService;

  @BeforeEach
  void setUp() {
    encryptionService = new DataEncryptionService(
        "test-master-encryption-key-256-bits-for-foodrush-2026",
        "fallback-jwt-secret"
    );
    encryptionService.registerConverterDelegate();
  }

  @Test
  @DisplayName("Should encrypt and decrypt sensitive strings with AES-256-GCM and unique random IVs")
  void shouldEncryptAndDecryptWithUniqueIv() {
    String token = "APP_USR-1234567890-seller-oauth-token";

    String encrypted1 = encryptionService.encrypt(token);
    String encrypted2 = encryptionService.encrypt(token);

    assertThat(encrypted1).startsWith(DataEncryptionService.CIPHER_PREFIX);
    assertThat(encrypted1).isNotEqualTo(token);
    assertThat(encrypted1).isNotEqualTo(encrypted2);
    assertThat(encryptionService.decrypt(encrypted1)).isEqualTo(token);
    assertThat(encryptionService.decrypt(encrypted2)).isEqualTo(token);
  }

  @Test
  @DisplayName("Should transparently read legacy plaintext values without prefix")
  void shouldReadLegacyPlaintextValuesSafely() {
    assertThat(encryptionService.decrypt("52998224725")).isEqualTo("52998224725");
    assertThat(encryptionService.decrypt("APP_USR-legacy-token")).isEqualTo("APP_USR-legacy-token");
  }

  @Test
  @DisplayName("Should reject tampered ciphertext via GCM authentication tag")
  void shouldRejectTamperedCiphertext() {
    String encrypted = encryptionService.encrypt("52998224725");
    String tampered = encrypted.substring(0, encrypted.length() - 4) + "AAAA";

    assertThatThrownBy(() -> encryptionService.decrypt(tampered))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Failed to decrypt");
  }

  @Test
  @DisplayName("Should produce deterministic normalized HMAC-SHA256 blind index for CPF")
  void shouldHashCpfDeterministicallyIgnoringFormatting() {
    String hashDigits = encryptionService.hashCpf("52998224725");
    String hashFormatted = encryptionService.hashCpf("529.982.247-25");

    assertThat(hashDigits).hasSize(64);
    assertThat(hashDigits).isEqualTo(hashFormatted);
    assertThat(encryptionService.hashCpf("11144477735")).isNotEqualTo(hashDigits);
  }

  @Test
  @DisplayName("Should convert entity attributes transparently via EncryptedStringConverter")
  void shouldConvertViaJpaConverter() {
    EncryptedStringConverter converter = new EncryptedStringConverter();
    String dbValue = converter.convertToDatabaseColumn("52998224725");

    assertThat(dbValue).startsWith(DataEncryptionService.CIPHER_PREFIX);
    assertThat(converter.convertToEntityAttribute(dbValue)).isEqualTo("52998224725");
  }

  @Test
  @DisplayName("Should transparently decrypt values encrypted with JWT_SECRET fallback and flag them for re-encryption")
  void shouldRotateFromJwtFallbackKeyToDedicatedEncryptionKey() {
    String jwtSecret = "railway-shared-jwt-secret-2026";
    String dedicatedKey = "new-dedicated-railway-data-encryption-key-2026";

    DataEncryptionService legacyFallbackService = new DataEncryptionService("", jwtSecret);
    String legacyCiphertext = legacyFallbackService.encrypt("52998224725");

    DataEncryptionService rotatedService = new DataEncryptionService(dedicatedKey, jwtSecret);

    assertThat(rotatedService.needsReEncryption(legacyCiphertext)).isTrue();
    assertThat(rotatedService.decrypt(legacyCiphertext)).isEqualTo("52998224725");

    String rotatedCiphertext = rotatedService.encrypt(rotatedService.decrypt(legacyCiphertext));
    assertThat(rotatedService.needsReEncryption(rotatedCiphertext)).isFalse();
    assertThat(rotatedService.decrypt(rotatedCiphertext)).isEqualTo("52998224725");
    assertThat(rotatedService.needsReEncryption("52998224725")).isTrue();
  }
}
