package com.foodrush.api.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

public record UserAddressResponseDTO(
    UUID id,
    String label,
    String cep,
    String street,
    String number,
    String complement,
    String neighborhood,
    String city,
    String state,
    BigDecimal latitude,
    BigDecimal longitude,
    boolean isDefault
) {}
