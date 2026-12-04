package com.foodrush.api.dto.response;

import com.foodrush.api.dto.request.OperatingHourDTO;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

public record RestaurantScheduleResponseDTO(
    UUID restaurantId,
    Boolean autoScheduleEnabled,
    Boolean effectivelyOpen,
    String closedReason,
    List<OperatingHourDTO> hours,
    List<RestaurantClosureResponseDTO> closures
) implements Serializable {}
