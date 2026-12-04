package com.foodrush.api.dto.request;

import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.LocalTime;

public record OperatingHourDTO(
    @NotNull(message = "O dia da semana é obrigatório")
    DayOfWeek dayOfWeek,

    @NotNull(message = "Informe se o dia está ativo")
    Boolean enabled,

    @NotNull(message = "O horário de abertura é obrigatório")
    LocalTime openTime,

    @NotNull(message = "O horário de fechamento é obrigatório")
    LocalTime closeTime
) implements Serializable {}
