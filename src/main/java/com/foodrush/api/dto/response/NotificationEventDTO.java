package com.foodrush.api.dto.response;

import com.foodrush.api.enums.OrderStatus;
import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificationEventDTO(
    String id,
    String type,
    String audience,
    UUID orderId,
    UUID restaurantId,
    UUID customerId,
    OrderStatus previousStatus,
    OrderStatus newStatus,
    String title,
    String message,
    OffsetDateTime occurredAt
) {}
