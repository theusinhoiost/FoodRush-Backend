package com.foodrush.api.dto.request;

import com.foodrush.api.enums.CouponDiscountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Payload to create a store coupon (restaurantId set) or global platform coupon (ADMIN only, restaurantId null)")
public record CouponRequestDTO(
    @NotBlank(message = "Coupon code is mandatory")
    @Size(min = 3, max = 40, message = "Coupon code must be between 3 and 40 characters")
    @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "Coupon code can only contain letters, numbers, hyphens, and underscores")
    @Schema(description = "Unique coupon code (stored uppercase)", example = "PIZZA15")
    String code,

    @Size(max = 200, message = "Description must not exceed 200 characters")
    @Schema(description = "Human-readable promotion description", example = "15% OFF em pizzas acima de R$ 50")
    String description,

    @Schema(description = "Owning restaurant UUID (null = global platform coupon, ADMIN only)")
    UUID restaurantId,

    @NotNull(message = "discountType is mandatory")
    @Schema(description = "Discount strategy: PERCENTAGE, FIXED, or FREE_DELIVERY", example = "PERCENTAGE")
    CouponDiscountType discountType,

    @DecimalMin(value = "0.00", message = "discountValue cannot be negative")
    @Schema(description = "Percentage (1-100) or fixed BRL value (ignored for FREE_DELIVERY)", example = "15.00")
    BigDecimal discountValue,

    @DecimalMin(value = "0.01", message = "maxDiscount must be positive")
    @Schema(description = "Optional maximum BRL cap when discountType is PERCENTAGE", example = "25.00")
    BigDecimal maxDiscount,

    @DecimalMin(value = "0.00", message = "minOrderValue cannot be negative")
    @Schema(description = "Minimum order subtotal required to apply this coupon", example = "40.00")
    BigDecimal minOrderValue,

    @Min(value = 1, message = "maxUses must be at least 1")
    @Schema(description = "Optional global usage limit (null = unlimited)", example = "100")
    Integer maxUses,

    @Min(value = 1, message = "maxUsesPerUser must be at least 1")
    @Schema(description = "Maximum times a single customer can use this coupon", example = "1", defaultValue = "1")
    Integer maxUsesPerUser,

    @Schema(description = "Optional promotion start timestamp")
    OffsetDateTime startsAt,

    @Schema(description = "Optional promotion expiration timestamp")
    OffsetDateTime expiresAt
) {}
