package com.foodrush.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

@Schema(description = "Payload to preview and validate a coupon code in the customer cart before checkout")
public record CouponValidateRequestDTO(
    @NotBlank(message = "Coupon code is mandatory")
    @Schema(description = "Coupon code typed by the customer", example = "FOODRUSH10")
    String code,

    @NotNull(message = "restaurantId is mandatory")
    UUID restaurantId,

    @NotNull(message = "subtotal is mandatory")
    @DecimalMin(value = "0.00", message = "subtotal cannot be negative")
    BigDecimal subtotal,

    @DecimalMin(value = "0.00", message = "deliveryFee cannot be negative")
    BigDecimal deliveryFee
) {}
