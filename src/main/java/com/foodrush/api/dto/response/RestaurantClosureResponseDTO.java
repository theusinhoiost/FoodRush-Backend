package com.foodrush.api.dto.response;

import com.foodrush.api.model.RestaurantClosure;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

public record RestaurantClosureResponseDTO(
    UUID id,
    LocalDate startDate,
    LocalDate endDate,
    String reason
) implements Serializable {

  public static RestaurantClosureResponseDTO fromEntity(RestaurantClosure entity) {
    return new RestaurantClosureResponseDTO(
        entity.getId(),
        entity.getStartDate(),
        entity.getEndDate(),
        entity.getReason()
    );
  }
}
