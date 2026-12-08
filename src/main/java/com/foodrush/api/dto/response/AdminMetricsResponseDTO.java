package com.foodrush.api.dto.response;

import java.math.BigDecimal;

public record AdminMetricsResponseDTO(
    long totalRestaurants,
    long connectedRestaurants,
    long trialRestaurants,
    long subscriptionRestaurants,
    long totalUsers,
    long totalOrders,
    BigDecimal totalGrossVolume,
    BigDecimal totalPlatformFees,
    BigDecimal estimatedMonthlyRecurringRevenue
) {}
