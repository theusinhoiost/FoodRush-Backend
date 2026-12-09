package com.foodrush.api.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Validates Mercado Pago webhook HMAC-SHA256 signatures delivered in the `x-signature` header.
 *
 * Official manifest template:
 *   id:<data.id>;request-id:<x-request-id>;ts:<ts>;
 * (only present fields are appended; alphanumeric data.id is lowercased per Mercado Pago docs).
 */
@Slf4j
@Component
public class MercadoPagoWebhookSignatureValidator {

  private static final String HMAC_SHA256 = "HmacSHA256";
  private static final String PLACEHOLDER_SECRET = "your_webhook_secret_here";

  private final String webhookSecret;

  public MercadoPagoWebhookSignatureValidator(
      @Value("${mercadopago.webhook-secret:}") String webhookSecret
  ) {
    this.webhookSecret = webhookSecret != null ? webhookSecret.trim() : "";
  }

  public boolean isValidationEnabled() {
    return !webhookSecret.isBlank() && !PLACEHOLDER_SECRET.equalsIgnoreCase(webhookSecret);
  }

  public boolean isValid(String xSignatureHeader, String xRequestIdHeader, String dataId) {
    if (!isValidationEnabled()) {
      log.debug("MERCADOPAGO_WEBHOOK_SECRET not configured; skipping x-signature validation.");
      return true;
    }

    if (xSignatureHeader == null || xSignatureHeader.isBlank()) {
      log.warn("Rejected Mercado Pago webhook: missing x-signature header.");
      return false;
    }

    String ts = null;
    String v1 = null;
    for (String part : xSignatureHeader.split(",")) {
      String[] kv = part.trim().split("=", 2);
      if (kv.length == 2) {
        String key = kv[0].trim().toLowerCase(Locale.ROOT);
        String value = kv[1].trim();
        if ("ts".equals(key)) {
          ts = value;
        } else if ("v1".equals(key)) {
          v1 = value;
        }
      }
    }

    if (ts == null || ts.isBlank() || v1 == null || v1.isBlank()) {
      log.warn("Rejected Mercado Pago webhook: malformed x-signature header.");
      return false;
    }

    String manifest = buildManifest(dataId, xRequestIdHeader, ts);
    String expectedHex = computeHmacSha256Hex(manifest, webhookSecret);

    boolean matches = MessageDigest.isEqual(
        expectedHex.getBytes(StandardCharsets.UTF_8),
        v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
    );

    if (!matches) {
      log.warn("Rejected Mercado Pago webhook: HMAC-SHA256 x-signature mismatch for dataId={}.", dataId);
    }
    return matches;
  }

  String buildManifest(String dataId, String xRequestId, String ts) {
    StringBuilder manifest = new StringBuilder();
    if (dataId != null && !dataId.isBlank()) {
      manifest.append("id:").append(dataId.trim().toLowerCase(Locale.ROOT)).append(';');
    }
    if (xRequestId != null && !xRequestId.isBlank()) {
      manifest.append("request-id:").append(xRequestId.trim()).append(';');
    }
    manifest.append("ts:").append(ts).append(';');
    return manifest.toString();
  }

  String computeHmacSha256Hex(String manifest, String secret) {
    try {
      Mac mac = Mac.getInstance(HMAC_SHA256);
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256));
      byte[] digest = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Failed to compute Mercado Pago webhook HMAC-SHA256", e);
    }
  }
}
