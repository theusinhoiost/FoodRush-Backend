package com.foodrush.api.dto.response;

import com.foodrush.api.enums.InvoiceStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record RestaurantInvoiceResponseDTO(
    UUID id,
    String referenceMonth,
    BigDecimal amount,
    InvoiceStatus status,
    String mpPaymentId,
    String qrCode,
    OffsetDateTime dueDate,
    OffsetDateTime paidAt,
    OffsetDateTime createdAt
) {}
