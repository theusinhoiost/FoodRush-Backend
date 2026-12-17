package com.foodrush.api.dto.response;

import com.foodrush.api.enums.CouponDiscountType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Coupon details returned to restaurant owners and platform administrators")
public record CouponResponseDTO(
    UUID id,
    String code,
    String description,
    String scope,
    UUID restaurantId,
    String restaurantName,
    CouponDiscountType discountType,
    BigDecimal discountValue,
    BigDecimal maxDiscount,
    BigDecimal minOrderValue,
    Integer maxUses,
    Integer currentUses,
    Integer maxUsesPerUser,
    OffsetDateTime startsAt,
    OffsetDateTime expiresAt,
    Boolean active,
    OffsetDateTime createdAt
) {}
