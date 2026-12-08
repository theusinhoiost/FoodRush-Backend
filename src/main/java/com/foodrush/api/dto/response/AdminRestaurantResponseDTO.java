package com.foodrush.api.dto.response;

import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.SubscriptionStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AdminRestaurantResponseDTO(
    UUID id,
    String tradeName,
    String cnpj,
    String phone,
    UUID ownerId,
    String ownerName,
    String ownerEmail,
    BigDecimal commissionRate,
    BillingModel billingModel,
    BigDecimal monthlyFee,
    SubscriptionStatus subscriptionStatus,
    OffsetDateTime subscriptionExpiresAt,
    boolean inActiveTrial,
    long trialDaysRemaining,
    boolean mpConnected,
    String mpCollectorId,
    OffsetDateTime mpConnectedAt,
    boolean isOpen,
    BigDecimal baseDeliveryFee
) {}
