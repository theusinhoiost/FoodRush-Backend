package com.foodrush.api.dto.response;

import com.foodrush.api.enums.CouponDiscountType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Result of coupon preview validation in the customer cart")
public record CouponValidateResponseDTO(
    boolean valid,
    String code,
    String description,
    String scope,
    CouponDiscountType discountType,
    BigDecimal discountAmount,
    BigDecimal finalTotal,
    String message
) {}
