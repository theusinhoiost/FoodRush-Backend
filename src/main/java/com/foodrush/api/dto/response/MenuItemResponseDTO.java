package com.foodrush.api.dto.response;

import com.foodrush.api.enums.MenuCategory;
import com.foodrush.api.enums.PizzaPricingRule;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(description = "Full menu item response including sizes, inventory, category, pizza rules, and complement groups")
public record MenuItemResponseDTO(
    @Schema(description = "Unique UUID of the menu item")
    UUID id,

    @Schema(description = "UUID of the owning restaurant")
    UUID restaurantId,

    @Schema(description = "Dish or item name", example = "Hambúrguer Smash Rush")
    String name,

    @Schema(description = "Item description", example = "Pão brioche, 2x smash burger 90g e queijo cheddar")
    String description,

    @Schema(description = "Base price of the dish", example = "29.90")
    BigDecimal basePrice,

    @Schema(description = "Availability status")
    Boolean available,

    @Schema(description = "Available size options")
    List<MenuItemSizeDetailDTO> sizes,

    @Schema(description = "Available complement and customization groups")
    List<ComplementGroupDetailDTO> complementGroups,

    @Schema(
        description = "Temporary presigned URL for the dish image",
        example = "https://storage.railway.app/bucket/menu-items/cccccccc-cccc-cccc-cccc-ccccccccccc1/dish.webp"
    )
    String imageUrl,

    @Schema(description = "Menu category (MAIN, PIZZA, SIDE, DRINK, DESSERT, COMBO)", example = "MAIN")
    MenuCategory category,

    @Schema(description = "Pizza flavor pricing strategy (HIGHEST_PRICE or AVERAGE_PRICE)", example = "HIGHEST_PRICE")
    PizzaPricingRule pizzaPricingRule,

    @Schema(description = "Whether this beverage is alcoholic (+18)", example = "false")
    Boolean alcoholic
) implements Serializable {
  public MenuItemResponseDTO(
      UUID id,
      UUID restaurantId,
      String name,
      String description,
      BigDecimal basePrice,
      Boolean available,
      List<MenuItemSizeDetailDTO> sizes,
      List<ComplementGroupDetailDTO> complementGroups,
      String imageUrl
  ) {
    this(id, restaurantId, name, description, basePrice, available, sizes, complementGroups, imageUrl,
        MenuCategory.MAIN, PizzaPricingRule.HIGHEST_PRICE, false);
  }
}


