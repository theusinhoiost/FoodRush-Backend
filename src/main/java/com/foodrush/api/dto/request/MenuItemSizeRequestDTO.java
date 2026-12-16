package com.foodrush.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(description = "Payload to define a specific size variation of a menu item")
public record MenuItemSizeRequestDTO(
    @NotBlank(message = "Size name is mandatory")
    @Size(max = 50, message = "Size name must not exceed 50 characters")
    @Schema(description = "Size label", example = "Grande (300g)")
    String name,

    @NotNull(message = "Price is mandatory")
    @DecimalMin(value = "0.0", inclusive = false, message = "Price must be greater than zero")
    @Schema(description = "Price for this size option", example = "38.90")
    BigDecimal price,

    @NotNull(message = "Stock quantity is mandatory")
    @Min(value = 0, message = "Stock quantity cannot be negative")
    @Schema(description = "Initial stock quantity available for sale", example = "25")
    Integer stockQuantity,

    @Schema(description = "Whether this size is currently available", defaultValue = "true")
    Boolean available,

    @Min(value = 1, message = "Initial stock must be at least 1")
    @Schema(description = "Reference initial stock used to calculate remaining percentage", example = "25")
    Integer initialStock,

    @Min(value = 1, message = "Low-stock alert percent must be between 1 and 100")
    @Max(value = 100, message = "Low-stock alert percent must be between 1 and 100")
    @Schema(description = "Alert threshold percentage (1-100)", example = "20", defaultValue = "20")
    Integer lowStockAlertPercent,

    @Min(value = 1, message = "Max flavors must be between 1 and 4")
    @Max(value = 4, message = "Max flavors must be between 1 and 4")
    @Schema(description = "Maximum pizza flavors allowed for this size (1-4)", example = "2", defaultValue = "1")
    Integer maxFlavors,

    @Min(value = 1, message = "Slices must be at least 1")
    @Schema(description = "Optional number of slices for pizza sizes", example = "8")
    Integer slices
) {
  public MenuItemSizeRequestDTO(String name, BigDecimal price, Integer stockQuantity, Boolean available) {
    this(name, price, stockQuantity, available, stockQuantity, 20, 1, null);
  }

  public MenuItemSizeRequestDTO(
      String name,
      BigDecimal price,
      Integer stockQuantity,
      Boolean available,
      Integer initialStock,
      Integer lowStockAlertPercent
  ) {
    this(name, price, stockQuantity, available, initialStock, lowStockAlertPercent, 1, null);
  }
}

