package com.foodrush.api.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MercadoPagoOAuthTokenResponseDTO(
    @JsonProperty("access_token") String accessToken,
    @JsonProperty("token_type") String tokenType,
    @JsonProperty("expires_in") Long expiresIn,
    @JsonProperty("scope") String scope,
    @JsonProperty("user_id") Long userId,
    @JsonProperty("refresh_token") String refreshToken,
    @JsonProperty("public_key") String publicKey,
    @JsonProperty("live_mode") Boolean liveMode
) {}
