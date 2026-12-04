package com.foodrush.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record RestaurantScheduleRequestDTO(
    @NotNull(message = "Informe se o horário automático está ativo")
    Boolean autoScheduleEnabled,

    @NotNull(message = "A lista de horários é obrigatória")
    @Valid
    List<OperatingHourDTO> hours
) {}
