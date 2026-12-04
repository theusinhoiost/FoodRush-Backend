package com.foodrush.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Payload to update stock quantity and low-stock alert threshold for a menu item size")
public record MenuItemSizeStockUpdateRequestDTO(
    @NotNull(message = "Stock quantity is mandatory")
    @Min(value = 0, message = "Stock quantity cannot be negative")
    @Schema(description = "Current available units in inventory", example = "30")
    Integer stockQuantity,

    @Min(value = 1, message = "Initial stock reference must be at least 1")
    @Schema(description = "Optional reference initial stock used to compute remaining percentage", example = "30")
    Integer initialStock,

    @Min(value = 1, message = "Low-stock alert percentage must be between 1 and 100")
    @Max(value = 100, message = "Low-stock alert percentage must be between 1 and 100")
    @Schema(description = "Percentage threshold (1-100) to trigger low-stock alerts", example = "20")
    Integer lowStockAlertPercent
) {}
