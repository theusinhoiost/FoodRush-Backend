package com.foodrush.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;

public record UserAddressRequestDTO(
    String label,
    String cep,
    String street,
    @NotBlank(message = "Número é obrigatório") String number,
    String complement,
    String neighborhood,
    String city,
    String state,
    BigDecimal latitude,
    BigDecimal longitude,
    Boolean isDefault
) {}
