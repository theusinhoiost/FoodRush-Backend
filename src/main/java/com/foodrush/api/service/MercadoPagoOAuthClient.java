package com.foodrush.api.service;

import com.foodrush.api.dto.response.MercadoPagoOAuthTokenResponseDTO;
import com.foodrush.api.exception.BusinessException;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Slf4j
@Service
public class MercadoPagoOAuthClient {

  private final RestClient restClient;
  private final String clientId;
  private final String clientSecret;

  public MercadoPagoOAuthClient(
      @Qualifier("mercadoPagoRestClient") RestClient restClient,
      @Value("${mercadopago.client-id:}") String clientId,
      @Value("${mercadopago.client-secret:}") String clientSecret
  ) {
    this.restClient = restClient;
    this.clientId = clientId;
    this.clientSecret = clientSecret;
  }

  public MercadoPagoOAuthTokenResponseDTO exchangeAuthorizationCode(String code, String redirectUri) {
    validateCredentials();

    Map<String, String> payload = Map.of(
        "client_id", clientId,
        "client_secret", clientSecret,
        "grant_type", "authorization_code",
        "code", code,
        "redirect_uri", redirectUri
    );

    return requestOAuthToken(payload, "exchange authorization code");
  }

  public MercadoPagoOAuthTokenResponseDTO refreshAccessToken(String refreshToken) {
    validateCredentials();

    Map<String, String> payload = Map.of(
        "client_id", clientId,
        "client_secret", clientSecret,
        "grant_type", "refresh_token",
        "refresh_token", refreshToken
    );

    return requestOAuthToken(payload, "refresh OAuth token");
  }

  private void validateCredentials() {
    if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
      throw new BusinessException(
          "Mercado Pago OAuth credentials (MERCADOPAGO_CLIENT_ID / MERCADOPAGO_CLIENT_SECRET) are not configured"
      );
    }
  }

  private MercadoPagoOAuthTokenResponseDTO requestOAuthToken(Map<String, String> payload, String operation) {
    try {
      MercadoPagoOAuthTokenResponseDTO response = restClient.post()
          .uri("/oauth/token")
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .body(MercadoPagoOAuthTokenResponseDTO.class);

      if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
        throw new BusinessException("Mercado Pago OAuth returned an empty access token");
      }

      return response;
    } catch (RestClientResponseException e) {
      log.error("Mercado Pago OAuth error during {} (status {}): {}",
          operation, e.getStatusCode().value(), e.getResponseBodyAsString());
      throw new BusinessException(
          "Mercado Pago OAuth error (" + e.getStatusCode().value() + "): " + e.getResponseBodyAsString()
      );
    } catch (RestClientException e) {
      log.error("Failed to communicate with Mercado Pago OAuth API during {}: {}", operation, e.getMessage(), e);
      throw new BusinessException("Failed to communicate with Mercado Pago OAuth API: " + e.getMessage());
    }
  }
}
