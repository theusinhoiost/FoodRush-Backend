package com.foodrush.api.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Size variation detail response")
public record MenuItemSizeDetailDTO(
    @Schema(description = "Unique UUID of the size option")
    UUID id,

    @Schema(description = "Size label", example = "Grande (300g)")
    String name,

    @Schema(description = "Size price", example = "38.90")
    BigDecimal price,

    @Schema(description = "Available units in inventory", example = "25")
    Integer stockQuantity,

    @Schema(description = "Reference initial stock quantity", example = "30")
    Integer initialStock,

    @Schema(description = "Configured low-stock alert percentage threshold (1-100)", example = "20")
    Integer lowStockAlertPercent,

    @Schema(description = "Remaining stock percentage relative to initialStock", example = "83")
    Integer stockPercent,

    @Schema(description = "Whether stock has reached or dropped below the configured alert threshold", example = "false")
    Boolean lowStock,

    @Schema(description = "Availability status")
    Boolean available,

    @Schema(description = "Maximum flavors allowed for buildable pizzas", example = "2")
    Integer maxFlavors,

    @Schema(description = "Optional number of slices for pizza sizes", example = "8")
    Integer slices
) implements Serializable {
  public MenuItemSizeDetailDTO(
      UUID id,
      String name,
      BigDecimal price,
      Integer stockQuantity,
      Integer initialStock,
      Integer lowStockAlertPercent,
      Integer stockPercent,
      Boolean lowStock,
      Boolean available
  ) {
    this(id, name, price, stockQuantity, initialStock, lowStockAlertPercent, stockPercent, lowStock, available, 1, null);
  }
}


