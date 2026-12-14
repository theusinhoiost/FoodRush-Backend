package com.foodrush.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MercadoPagoWebhookSignatureValidatorTest {

  private static final String SECRET = "super-secret-mp-webhook-key-2026";

  @Test
  @DisplayName("Should accept valid HMAC-SHA256 x-signature matching Mercado Pago manifest")
  void shouldAcceptValidSignature() {
    MercadoPagoWebhookSignatureValidator validator = new MercadoPagoWebhookSignatureValidator(SECRET);
    String ts = "1733710000";
    String requestId = "req-abc-123";
    String dataId = "987654321";

    String manifest = "id:987654321;request-id:req-abc-123;ts:1733710000;";
    String validV1 = validator.computeHmacSha256Hex(manifest, SECRET);
    String header = "ts=" + ts + ",v1=" + validV1;

    assertThat(validator.isValidationEnabled()).isTrue();
    assertThat(validator.isValid(header, requestId, dataId)).isTrue();
  }

  @Test
  @DisplayName("Should reject missing, malformed, or tampered x-signature when secret is configured")
  void shouldRejectInvalidSignatures() {
    MercadoPagoWebhookSignatureValidator validator = new MercadoPagoWebhookSignatureValidator(SECRET);

    assertThat(validator.isValid(null, "req-1", "123")).isFalse();
    assertThat(validator.isValid("malformed-header", "req-1", "123")).isFalse();
    assertThat(validator.isValid("ts=1733710000,v1=deadbeef", "req-1", "123")).isFalse();
  }

  @Test
  @DisplayName("Should skip validation transparently when MERCADOPAGO_WEBHOOK_SECRET is blank or placeholder")
  void shouldSkipWhenSecretNotConfigured() {
    MercadoPagoWebhookSignatureValidator blankValidator = new MercadoPagoWebhookSignatureValidator("");
    MercadoPagoWebhookSignatureValidator placeholderValidator =
        new MercadoPagoWebhookSignatureValidator("your_webhook_secret_here");

    assertThat(blankValidator.isValidationEnabled()).isFalse();
    assertThat(blankValidator.isValid(null, null, "123")).isTrue();
    assertThat(placeholderValidator.isValidationEnabled()).isFalse();
    assertThat(placeholderValidator.isValid(null, null, "123")).isTrue();
  }
}
