package com.foodrush.api.dto.request;

import com.foodrush.api.validation.StrongPassword;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequestDTO(
    @NotBlank(message = "Informe o e-mail ou telefone cadastrado")
    String identifier,

    @NotBlank(message = "Informe o código de 6 dígitos recebido no WhatsApp")
    @Pattern(regexp = "^\\d{6}$", message = "O código deve conter exatamente 6 dígitos numéricos")
    String code,

    @NotBlank(message = "Informe a nova senha")
    @Size(max = 100, message = "A nova senha deve ter no máximo 100 caracteres")
    @StrongPassword
    String newPassword
) {}
