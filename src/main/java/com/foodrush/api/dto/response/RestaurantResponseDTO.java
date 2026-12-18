package com.foodrush.api.dto.response;

import com.foodrush.api.model.Restaurant;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Response representation of a registered restaurant")
public record RestaurantResponseDTO(
  @Schema(
    description = "Unique UUID of the restaurant",
    example = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1"
  )
  UUID id,

  @Schema(
    description = "UUID of the owner user",
    example = "22222222-2222-2222-2222-222222222222"
  )
  UUID ownerId,

  @Schema(
    description = "Commercial trade name",
    example = "FoodRush Burger Artesanal"
  )
  String tradeName,

  @Schema(description = "14-digit CNPJ", example = "48555407000133")
  String cnpj,

  @Schema(description = "Base delivery fee in BRL", example = "6.90")
  BigDecimal baseDeliveryFee,

  @Schema(description = "Geographic latitude", example = "-23.550520")
  BigDecimal latitude,

  @Schema(description = "Geographic longitude", example = "-46.633309")
  BigDecimal longitude,

  @Schema(description = "Complete resolved postal address")
  AddressResponseDTO address,

  @Schema(
    description = "Whether the restaurant is currently open for orders",
    example = "true"
  )
  Boolean isOpen,

  @Schema(
    description = "FoodRush platform commission rate in percent",
    example = "10.00"
  )
  BigDecimal commissionRate,

  @Schema(
    description = "Whether the restaurant is connected to Mercado Pago for split payments",
    example = "true"
  )
  Boolean mpConnected,

  @Schema(
    description = "Mercado Pago collector identifier of the restaurant partner",
    example = "123456789"
  )
  String mpCollectorId,

  @Schema(
    description = "Temporary presigned URL for the restaurant logo/avatar image",
    example = "https://storage.railway.app/bucket/restaurants/bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1/logo.webp"
  )
  String imageUrl,

  @Schema(
    description = "Temporary presigned URL for the restaurant background banner/cover image",
    example = "https://storage.railway.app/bucket/restaurant-banners/bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1/banner.webp"
  )
  String bannerUrl,

  @Schema(
    description = "Whether the restaurant uses automatic weekly operating hours",
    example = "true"
  )
  Boolean autoScheduleEnabled,

  @Schema(
    description = "Optional human-readable reason when the restaurant is closed (e.g., scheduled holiday or outside hours)",
    example = "Fechado de 24/12/2026 até 26/12/2026 (Recesso de Natal)"
  )
  String closedReason,

  @Schema(
    description = "Additional delivery fee charged per kilometer in BRL",
    example = "1.50"
  )
  BigDecimal feePerKm,

  @Schema(
    description = "Maximum delivery radius in kilometers (null means no limit)",
    example = "10.00"
  )
  BigDecimal maxDeliveryRadiusKm,

  @Schema(
    description = "Minimum order subtotal required to place an order in BRL",
    example = "25.00"
  )
  BigDecimal minOrderValue
) implements Serializable {
  public RestaurantResponseDTO(
    UUID id,
    UUID ownerId,
    String tradeName,
    String cnpj,
    BigDecimal baseDeliveryFee,
    BigDecimal latitude,
    BigDecimal longitude,
    AddressResponseDTO address,
    Boolean isOpen,
    BigDecimal commissionRate,
    Boolean mpConnected,
    String mpCollectorId,
    String imageUrl,
    String bannerUrl,
    Boolean autoScheduleEnabled,
    String closedReason
  ) {
    this(
      id, ownerId, tradeName, cnpj, baseDeliveryFee, latitude, longitude,
      address, isOpen, commissionRate, mpConnected, mpCollectorId,
      imageUrl, bannerUrl, autoScheduleEnabled, closedReason,
      new BigDecimal("1.50"), null, BigDecimal.ZERO
    );
  }
  public RestaurantResponseDTO(
    UUID id,
    UUID ownerId,
    String tradeName,
    String cnpj,
    BigDecimal baseDeliveryFee,
    BigDecimal latitude,
    BigDecimal longitude,
    AddressResponseDTO address,
    Boolean isOpen,
    BigDecimal commissionRate,
    Boolean mpConnected,
    String mpCollectorId,
    String imageUrl,
    String bannerUrl
  ) {
    this(
      id, ownerId, tradeName, cnpj, baseDeliveryFee, latitude, longitude,
      address, isOpen, commissionRate, mpConnected, mpCollectorId,
      imageUrl, bannerUrl, false, null
    );
  }

  public static RestaurantResponseDTO fromEntity(Restaurant restaurant) {
    return fromEntity(restaurant, null, null, restaurant.getIsOpen(), null);
  }

  public static RestaurantResponseDTO fromEntity(Restaurant restaurant, String imageUrl) {
    return fromEntity(restaurant, imageUrl, null, restaurant.getIsOpen(), null);
  }

  public static RestaurantResponseDTO fromEntity(
    Restaurant restaurant,
    String imageUrl,
    String bannerUrl
  ) {
    return fromEntity(restaurant, imageUrl, bannerUrl, restaurant.getIsOpen(), null);
  }

  public static RestaurantResponseDTO fromEntity(
    Restaurant restaurant,
    String imageUrl,
    String bannerUrl,
    Boolean effectiveIsOpen,
    String closedReason
  ) {
    return new RestaurantResponseDTO(
      restaurant.getId(),
      restaurant.getOwner() != null ? restaurant.getOwner().getId() : null,
      restaurant.getTradeName(),
      restaurant.getCnpj(),
      restaurant.getBaseDeliveryFee(),
      restaurant.getLatitude(),
      restaurant.getLongitude(),
      restaurant.getAddress() != null ? AddressResponseDTO.fromEntity(restaurant.getAddress()) : null,
      effectiveIsOpen != null ? effectiveIsOpen : restaurant.getIsOpen(),
      restaurant.getCommissionRate() != null ? restaurant.getCommissionRate() : new BigDecimal("10.00"),
      Boolean.TRUE.equals(restaurant.getMpConnected()),
      restaurant.getMpCollectorId(),
      imageUrl,
      bannerUrl,
      Boolean.TRUE.equals(restaurant.getAutoScheduleEnabled()),
      closedReason,
      restaurant.getFeePerKm() != null ? restaurant.getFeePerKm() : new BigDecimal("1.50"),
      restaurant.getMaxDeliveryRadiusKm(),
      restaurant.getMinOrderValue() != null ? restaurant.getMinOrderValue() : BigDecimal.ZERO
    );
  }
}