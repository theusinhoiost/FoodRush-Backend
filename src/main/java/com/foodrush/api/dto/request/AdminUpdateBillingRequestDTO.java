package com.foodrush.api.dto.request;

import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.SubscriptionStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record AdminUpdateBillingRequestDTO(
    @NotNull BillingModel billingModel,
    @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal commissionRate,
    @DecimalMin("0.00") BigDecimal monthlyFee,
    SubscriptionStatus subscriptionStatus
) {}
