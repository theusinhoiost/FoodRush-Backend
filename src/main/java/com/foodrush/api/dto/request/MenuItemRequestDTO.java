package com.foodrush.api.dto.request;

import com.foodrush.api.enums.MenuCategory;
import com.foodrush.api.enums.PizzaPricingRule;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Payload to create or update a dish or menu item in a restaurant's catalog")
public record MenuItemRequestDTO(
    @NotBlank(message = "Item name is mandatory")
    @Size(max = 100, message = "Name must not exceed 100 characters")
    @Schema(description = "Dish or item name", example = "Hambúrguer Smash Rush")
    String name,

    @Schema(description = "Detailed description and ingredients", example = "Pão brioche, 2x smash burger 90g, queijo cheddar inglês e maionese defumada")
    String description,

    @NotNull(message = "Base price is mandatory")
    @DecimalMin(value = "0.0", inclusive = true, message = "Base price cannot be negative")
    @Schema(description = "Base price when no specific size is selected", example = "29.90")
    BigDecimal basePrice,

    @Schema(description = "Whether this dish is currently active and visible on the menu", defaultValue = "true")
    Boolean available,

    @Valid
    @Schema(description = "Optional list of size variations for this item")
    List<MenuItemSizeRequestDTO> sizes,

    @Valid
    @Schema(description = "Optional list of customization/complement groups")
    List<ComplementGroupRequestDTO> complementGroups,

    @Schema(description = "Menu category (MAIN, PIZZA, SIDE, DRINK, DESSERT, COMBO)", defaultValue = "MAIN")
    MenuCategory category,

    @Schema(description = "Pizza flavor pricing strategy (HIGHEST_PRICE or AVERAGE_PRICE)", defaultValue = "HIGHEST_PRICE")
    PizzaPricingRule pizzaPricingRule,

    @Schema(description = "Whether this drink is alcoholic (+18)", defaultValue = "false")
    Boolean alcoholic
) {
  public MenuItemRequestDTO(
      String name,
      String description,
      BigDecimal basePrice,
      Boolean available,
      List<MenuItemSizeRequestDTO> sizes,
      List<ComplementGroupRequestDTO> complementGroups
  ) {
    this(name, description, basePrice, available, sizes, complementGroups, MenuCategory.MAIN, PizzaPricingRule.HIGHEST_PRICE, false);
  }
}

