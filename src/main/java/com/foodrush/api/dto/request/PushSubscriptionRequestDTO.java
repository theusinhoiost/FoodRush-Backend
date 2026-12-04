package com.foodrush.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record PushSubscriptionRequestDTO(
    @NotBlank(message = "O endpoint da assinatura push é obrigatório")
    String endpoint,

    @NotBlank(message = "A chave p256dh é obrigatória")
    String p256dh,

    @NotBlank(message = "O segredo auth é obrigatório")
    String auth
) {}
