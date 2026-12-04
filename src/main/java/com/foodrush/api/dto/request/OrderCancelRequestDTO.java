package com.foodrush.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Payload for cancelling an order (reason is mandatory for restaurant/admin cancellations)")
public record OrderCancelRequestDTO(
    @Size(max = 500, message = "Cancellation reason must not exceed 500 characters")
    @Schema(description = "Reason for cancelling the order", example = "Ingrediente principal esgotado no momento")
    String reason
) {}
