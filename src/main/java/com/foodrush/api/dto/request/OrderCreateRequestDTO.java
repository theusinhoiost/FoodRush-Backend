package com.foodrush.api.dto.request;

import com.foodrush.api.enums.OrderPaymentMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(description = "Payload to create a new delivery order")
public record OrderCreateRequestDTO(
    @NotNull(message = "customerId is mandatory")
    @Schema(description = "UUID of the customer placing the order", example = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    UUID customerId,

    @NotNull(message = "restaurantId is mandatory")
    @Schema(description = "UUID of the restaurant fulfilling the order", example = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")
    UUID restaurantId,

    @Schema(description = "Delivery address string or full street details", example = "Rua Augusta, 100, Apto 42 - Consolação, São Paulo - SP")
    String deliveryAddress,

    @Schema(description = "Client-supplied idempotency key to prevent accidental duplicate orders", example = "foodrush-ord-key-991283")
    String idempotencyKey,

    @NotEmpty(message = "Order must have at least one item")
    @Valid
    @Schema(description = "List of items contained in this order")
    List<OrderItemRequestDTO> items,

    @Schema(description = "Payment method: ONLINE (Pix/Card), CASH_ON_DELIVERY, or CARD_ON_DELIVERY", example = "ONLINE")
    OrderPaymentMethod paymentMethod,

    @DecimalMin(value = "0.00", message = "changeFor must be positive")
    @Schema(description = "When paying with CASH_ON_DELIVERY, the bill value the customer needs change for", example = "100.00")
    BigDecimal changeFor,

    @Schema(description = "Optional promotional coupon code", example = "FOODRUSH10")
    String couponCode
) {
  public OrderCreateRequestDTO(
      UUID customerId,
      UUID restaurantId,
      String deliveryAddress,
      String idempotencyKey,
      List<OrderItemRequestDTO> items
  ) {
    this(customerId, restaurantId, deliveryAddress, idempotencyKey, items, OrderPaymentMethod.ONLINE, null, null);
  }

  public OrderCreateRequestDTO(
      UUID customerId,
      UUID restaurantId,
      String deliveryAddress,
      String idempotencyKey,
      List<OrderItemRequestDTO> items,
      OrderPaymentMethod paymentMethod,
      BigDecimal changeFor
  ) {
    this(customerId, restaurantId, deliveryAddress, idempotencyKey, items, paymentMethod, changeFor, null);
  }
}
