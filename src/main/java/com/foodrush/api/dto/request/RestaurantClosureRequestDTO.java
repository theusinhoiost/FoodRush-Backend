package com.foodrush.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RestaurantClosureRequestDTO(
    @NotNull(message = "A data inicial é obrigatória")
    LocalDate startDate,

    @NotNull(message = "A data final é obrigatória")
    LocalDate endDate,

    @Size(max = 200, message = "O motivo deve ter no máximo 200 caracteres")
    String reason
) {}
