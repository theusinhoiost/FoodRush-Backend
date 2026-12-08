package com.foodrush.api.dto.response;

import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.SubscriptionStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record RestaurantBillingResponseDTO(
    UUID restaurantId,
    String tradeName,
    BillingModel billingModel,
    BigDecimal commissionRate,
    BigDecimal monthlyFee,
    SubscriptionStatus subscriptionStatus,
    OffsetDateTime subscriptionExpiresAt,
    boolean inActiveTrial,
    long trialDaysRemaining,
    boolean commissionFree,
    List<RestaurantInvoiceResponseDTO> invoices
) {}
