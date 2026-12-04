package com.foodrush.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequestDTO(
    @NotBlank(message = "Informe o e-mail ou telefone cadastrado")
    String identifier
) {}
