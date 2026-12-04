package com.foodrush.api.service;

import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Unified WhatsApp notification provider.
 * Supports:
 * - "evolution": self-hosted Evolution API (POST {apiUrl}/message/sendText/{instance})
 * - "meta": official Meta WhatsApp Cloud API (POST {apiUrl}/{phoneNumberId}/messages)
 * - "none": logs safely without making external HTTP calls (dev/unconfigured environments)
 */
@Slf4j
@Service
public class WhatsAppNotificationService {

  private final String provider;
  private final String apiUrl;
  private final String apiToken;
  private final String instance;
  private final String phoneNumberId;
  private final RestClient restClient;

  public WhatsAppNotificationService(
      @Value("${app.whatsapp.provider:none}") String provider,
      @Value("${app.whatsapp.api-url:}") String apiUrl,
      @Value("${app.whatsapp.api-token:}") String apiToken,
      @Value("${app.whatsapp.instance:foodrush}") String instance,
      @Value("${app.whatsapp.phone-number-id:}") String phoneNumberId
  ) {
    this.provider = provider != null ? provider.trim().toLowerCase() : "none";
    this.apiUrl = apiUrl != null ? apiUrl.trim().replaceAll("/+$", "") : "";
    this.apiToken = apiToken != null ? apiToken.trim() : "";
    this.instance = instance != null ? instance.trim() : "foodrush";
    this.phoneNumberId = phoneNumberId != null ? phoneNumberId.trim() : "";
    this.restClient = RestClient.builder().build();
  }

  public boolean isConfigured() {
    if ("evolution".equals(provider)) {
      return !apiUrl.isBlank() && !apiToken.isBlank() && !instance.isBlank();
    }
    if ("meta".equals(provider)) {
      return !apiUrl.isBlank() && !apiToken.isBlank() && !phoneNumberId.isBlank();
    }
    return false;
  }

  public boolean sendText(String rawPhone, String message) {
    String phone = normalizeBrazilianPhone(rawPhone);
    if (phone == null || message == null || message.isBlank()) {
      return false;
    }

    if (!isConfigured()) {
      log.info("[WHATSAPP:{}] Mensagem para {}: {}", provider, maskPhone(phone), message);
      return false;
    }

    try {
      if ("evolution".equals(provider)) {
        String url = apiUrl + "/message/sendText/" + instance;
        restClient
            .post()
            .uri(url)
            .header("apikey", apiToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("number", phone, "text", message))
            .retrieve()
            .toBodilessEntity();
        log.info("[WHATSAPP:evolution] Mensagem enviada para {}", maskPhone(phone));
        return true;
      }

      if ("meta".equals(provider)) {
        String url = apiUrl + "/" + phoneNumberId + "/messages";
        restClient
            .post()
            .uri(url)
            .header("Authorization", "Bearer " + apiToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of(
                "messaging_product", "whatsapp",
                "to", phone,
                "type", "text",
                "text", Map.of("body", message)
            ))
            .retrieve()
            .toBodilessEntity();
        log.info("[WHATSAPP:meta] Mensagem enviada para {}", maskPhone(phone));
        return true;
      }
    } catch (Exception ex) {
      log.warn("[WHATSAPP:{}] Falha ao enviar mensagem para {}: {}", provider, maskPhone(phone), ex.getMessage());
    }
    return false;
  }

  public String normalizeBrazilianPhone(String raw) {
    if (raw == null || raw.isBlank()) return null;
    String digits = raw.replaceAll("\\D", "");
    if (digits.length() < 10) return null;
    if (digits.startsWith("55") && digits.length() >= 12) {
      return digits;
    }
    return "55" + digits;
  }

  private String maskPhone(String phone) {
    if (phone == null || phone.length() < 6) return "***";
    return phone.substring(0, 4) + "****" + phone.substring(phone.length() - 4);
  }
}
