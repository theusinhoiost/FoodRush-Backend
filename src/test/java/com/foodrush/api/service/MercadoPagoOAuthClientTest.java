package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.foodrush.api.dto.response.MercadoPagoOAuthTokenResponseDTO;
import com.foodrush.api.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MercadoPagoOAuthClientTest {

  @Test
  @DisplayName("Should exchange authorization code for Mercado Pago OAuth tokens")
  void shouldExchangeAuthorizationCodeSuccessfully() {
    RestClient.Builder builder = RestClient.builder().baseUrl("https://api.mercadopago.com");
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    server.expect(requestTo("https://api.mercadopago.com/oauth/token"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andRespond(withSuccess("""
            {
              "access_token": "APP_USR-seller-access-token",
              "token_type": "bearer",
              "expires_in": 15552000,
              "scope": "offline_access read write",
              "user_id": 123456789,
              "refresh_token": "TG-seller-refresh-token",
              "public_key": "APP_USR-seller-public-key",
              "live_mode": true
            }
            """, MediaType.APPLICATION_JSON));

    MercadoPagoOAuthClient client = new MercadoPagoOAuthClient(builder.build(), "client-id-123", "client-secret-456");

    MercadoPagoOAuthTokenResponseDTO result = client.exchangeAuthorizationCode(
        "TG-code-789", "https://food-rush-web.vercel.app/profile"
    );

    server.verify();
    assertThat(result.accessToken()).isEqualTo("APP_USR-seller-access-token");
    assertThat(result.refreshToken()).isEqualTo("TG-seller-refresh-token");
    assertThat(result.userId()).isEqualTo(123456789L);
    assertThat(result.liveMode()).isTrue();
  }

  @Test
  @DisplayName("Should throw BusinessException when OAuth credentials are not configured")
  void shouldThrowWhenCredentialsAreMissing() {
    RestClient restClient = RestClient.builder().baseUrl("https://api.mercadopago.com").build();
    MercadoPagoOAuthClient client = new MercadoPagoOAuthClient(restClient, "", "");

    assertThatThrownBy(() -> client.exchangeAuthorizationCode("TG-code", "https://food-rush-web.vercel.app/profile"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("MERCADOPAGO_CLIENT_ID");
  }

  @Test
  @DisplayName("Should throw BusinessException when Mercado Pago returns HTTP 400")
  void shouldThrowWhenMercadoPagoRejectsCode() {
    RestClient.Builder builder = RestClient.builder().baseUrl("https://api.mercadopago.com");
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    server.expect(requestTo("https://api.mercadopago.com/oauth/token"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withBadRequest().body("{\"message\":\"invalid_grant\"}").contentType(MediaType.APPLICATION_JSON));

    MercadoPagoOAuthClient client = new MercadoPagoOAuthClient(builder.build(), "client-id-123", "client-secret-456");

    assertThatThrownBy(() -> client.exchangeAuthorizationCode("TG-expired", "https://food-rush-web.vercel.app/profile"))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("400")
        .hasMessageContaining("invalid_grant");
  }
}
