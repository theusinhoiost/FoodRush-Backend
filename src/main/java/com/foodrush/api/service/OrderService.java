package com.foodrush.api.service;

import com.foodrush.api.dto.request.OrderCreateRequestDTO;
import com.foodrush.api.dto.request.OrderItemComplementRequestDTO;
import com.foodrush.api.dto.request.OrderItemRequestDTO;
import com.foodrush.api.dto.response.OrderItemComplementResponseDTO;
import com.foodrush.api.dto.response.OrderItemResponseDTO;
import com.foodrush.api.dto.response.OrderResponseDTO;
import com.foodrush.api.dto.response.PageResponseDTO;
import com.foodrush.api.enums.ComplementGroupType;
import com.foodrush.api.enums.MenuCategory;
import com.foodrush.api.enums.OrderPaymentMethod;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.PizzaPricingRule;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.*;
import com.foodrush.api.producer.OrderEventProducer;
import com.foodrush.api.repository.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

  private static final long CLIENT_CANCEL_WINDOW_SECONDS = 300L; // 5 minutes

  private final OrderRepository orderRepository;
  private final UserRepository userRepository;
  private final RestaurantRepository restaurantRepository;
  private final MenuItemRepository menuItemRepository;
  private final MenuItemSizeRepository menuItemSizeRepository;
  private final ComplementItemRepository complementItemRepository;
  private final OrderEventProducer orderEventProducer;
  private final DeliveryCalculationService deliveryCalculationService;
  private final PaymentRefundService paymentRefundService;

  @Autowired(required = false)
  private RestaurantScheduleService restaurantScheduleService;

  @Autowired(required = false)
  private CouponService couponService;

  @Transactional
  public OrderResponseDTO create(OrderCreateRequestDTO dto) {
    // 1. Idempotency Check
    if (dto.idempotencyKey() != null && !dto.idempotencyKey().isBlank()) {
      var existingOrder = orderRepository.findByIdempotencyKey(dto.idempotencyKey());
      if (existingOrder.isPresent()) {
        log.info("Idempotent order request detected for key: {}", dto.idempotencyKey());
        return toDTO(existingOrder.get());
      }
    }

    // 2. Validate Customer
    User customer = userRepository.findById(dto.customerId())
        .orElseThrow(() -> new BusinessException("Customer not found with ID: " + dto.customerId()));

    if (!Boolean.TRUE.equals(customer.getActive())) {
      throw new BusinessException("Customer account is inactive and cannot place orders");
    }

    if (customer.getRole() == RoleType.RESTAURANT) {
      throw new BusinessException("Restaurant accounts cannot place orders");
    }

    // 3. Validate Restaurant & Operational Status
    Restaurant restaurant = restaurantRepository.findById(dto.restaurantId())
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + dto.restaurantId()));

    if (restaurantScheduleService != null) {
      var eval = restaurantScheduleService.evaluateOpenStatus(restaurant);
      if (!eval.open()) {
        String detail = eval.closedReason() != null
            ? "Cannot place order: " + eval.closedReason()
            : "Cannot place order: Restaurant is currently closed";
        throw new BusinessException(detail);
      }
    } else if (!Boolean.TRUE.equals(restaurant.getIsOpen())) {
      throw new BusinessException("Cannot place order: Restaurant is currently closed");
    }

    OrderPaymentMethod paymentMethod = dto.paymentMethod() != null
        ? dto.paymentMethod()
        : OrderPaymentMethod.ONLINE;

    if (paymentMethod == OrderPaymentMethod.ONLINE && !restaurant.isMercadoPagoConnected()) {
      throw new BusinessException("Cannot place order: Restaurant has not connected a Mercado Pago account for payments yet");
    }

    // 4. Resolve Delivery Address & Calculate Delivery Fee
    String destinationAddress = dto.deliveryAddress();
    BigDecimal calculatedDeliveryFee = restaurant.getBaseDeliveryFee() != null
        ? restaurant.getBaseDeliveryFee()
        : BigDecimal.ZERO;

    if (destinationAddress == null || destinationAddress.isBlank()) {
      if (customer.getAddress() != null) {
        Address addr = customer.getAddress();
        destinationAddress = String.format("%s, %s%s, %s, %s - %s (CEP: %s)",
            addr.getStreet(),
            addr.getNumber(),
            addr.getComplement() != null && !addr.getComplement().isBlank() ? " - " + addr.getComplement() : "",
            addr.getNeighborhood(),
            addr.getCity(),
            addr.getState(),
            addr.getCep());

        // Dynamic delivery fee calculation if coordinates are present
        if (addr.getLatitude() != null && addr.getLongitude() != null
            && restaurant.getLatitude() != null && restaurant.getLongitude() != null) {
          var estimate = deliveryCalculationService.calculateEstimate(
              addr.getLatitude(),
              addr.getLongitude(),
              restaurant
          );
          calculatedDeliveryFee = estimate.totalDeliveryFee();
        }
      } else {
        throw new BusinessException("Delivery address is mandatory since customer has no saved default address");
      }
    }

    // 5. Build and validate Order Items
    OrderStatus initialStatus = paymentMethod == OrderPaymentMethod.ONLINE
        ? OrderStatus.CREATED
        : OrderStatus.PAID;

    Order order = Order.builder()
        .customer(customer)
        .restaurant(restaurant)
        .status(initialStatus)
        .deliveryFee(calculatedDeliveryFee)
        .deliveryAddress(destinationAddress)
        .idempotencyKey(dto.idempotencyKey() != null && !dto.idempotencyKey().isBlank() ? dto.idempotencyKey() : null)
        .paymentMethod(paymentMethod)
        .changeFor(paymentMethod == OrderPaymentMethod.CASH_ON_DELIVERY ? dto.changeFor() : null)
        .items(new ArrayList<>())
        .build();

    BigDecimal calculatedSubtotal = BigDecimal.ZERO;

    for (OrderItemRequestDTO itemDTO : dto.items()) {
      if (itemDTO.quantity() == null || itemDTO.quantity() <= 0) {
        throw new BusinessException("Item quantity must be greater than zero");
      }

      MenuItem menuItem = menuItemRepository.findById(itemDTO.menuItemId())
          .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + itemDTO.menuItemId()));

      if (!menuItem.getRestaurant().getId().equals(restaurant.getId())) {
        throw new BusinessException(String.format("Menu item '%s' does not belong to restaurant '%s'",
            menuItem.getName(), restaurant.getTradeName()));
      }

      if (!Boolean.TRUE.equals(menuItem.getAvailable())) {
        throw new BusinessException("Menu item '" + menuItem.getName() + "' is currently unavailable");
      }

      BigDecimal unitPrice;
      MenuItemSize selectedSize = null;

      if (itemDTO.sizeId() != null) {
        selectedSize = menuItemSizeRepository.findByIdWithPessimisticLock(itemDTO.sizeId())
            .orElseThrow(() -> new BusinessException("Menu item size not found with ID: " + itemDTO.sizeId()));

        if (!selectedSize.getMenuItem().getId().equals(menuItem.getId())) {
          throw new BusinessException("Size does not belong to the specified menu item");
        }

        if (!Boolean.TRUE.equals(selectedSize.getAvailable())) {
          throw new BusinessException("Selected size is currently unavailable");
        }

        if (selectedSize.getStockQuantity() != null && selectedSize.getStockQuantity() < itemDTO.quantity()) {
          throw new BusinessException(String.format("Insufficient stock for size '%s'. Available: %d, Requested: %d",
              selectedSize.getName(), selectedSize.getStockQuantity(), itemDTO.quantity()));
        }

        // Deduct stock safely
        if (selectedSize.getStockQuantity() != null) {
          selectedSize.setStockQuantity(selectedSize.getStockQuantity() - itemDTO.quantity());
          menuItemSizeRepository.save(selectedSize);
        }

        unitPrice = selectedSize.getPrice();
      } else {
        unitPrice = menuItem.getBasePrice();
      }

      // Calculate complements and validate complement groups (with buildable PIZZA flavor pricing)
      boolean isPizza = menuItem.getCategory() == MenuCategory.PIZZA;
      BigDecimal complementsSubtotal = BigDecimal.ZERO;
      List<OrderItemComplement> complementEntities = new ArrayList<>();
      List<OrderItemComplement> flavorEntities = new ArrayList<>();
      List<BigDecimal> flavorPrices = new ArrayList<>();
      Map<UUID, Integer> selectedQtyByGroup = new HashMap<>();

      if (itemDTO.complements() != null) {
        for (OrderItemComplementRequestDTO compDTO : itemDTO.complements()) {
          ComplementItem complementItem = complementItemRepository.findById(compDTO.complementItemId())
              .orElseThrow(() -> new BusinessException("Complement item not found with ID: " + compDTO.complementItemId()));

          if (!Boolean.TRUE.equals(complementItem.getAvailable())) {
            throw new BusinessException("Complement '" + complementItem.getName() + "' is currently unavailable");
          }

          if (complementItem.getGroup() != null && complementItem.getGroup().getMenuItem() != null) {
            if (!complementItem.getGroup().getMenuItem().getId().equals(menuItem.getId())) {
              throw new BusinessException(String.format("Complement '%s' does not belong to menu item '%s'",
                  complementItem.getName(), menuItem.getName()));
            }
          }

          int compQty = compDTO.quantity() != null && compDTO.quantity() > 0 ? compDTO.quantity() : 1;
          BigDecimal compPrice = complementItem.getPrice() != null ? complementItem.getPrice() : BigDecimal.ZERO;
          boolean isFlavorOption = isPizza
              && complementItem.getGroup() != null
              && complementItem.getGroup().getGroupType() == ComplementGroupType.FLAVOR;

          if (complementItem.getGroup() != null) {
            UUID groupId = complementItem.getGroup().getId();
            selectedQtyByGroup.put(groupId, selectedQtyByGroup.getOrDefault(groupId, 0) + compQty);
          }

          OrderItemComplement complement = OrderItemComplement.builder()
              .complementItem(complementItem)
              .name(complementItem.getName())
              .price(compPrice)
              .quantity(compQty)
              .build();

          if (isFlavorOption) {
            BigDecimal effectiveFlavorPrice = compPrice.compareTo(BigDecimal.ZERO) > 0 ? compPrice : unitPrice;
            for (int f = 0; f < compQty; f++) {
              flavorPrices.add(effectiveFlavorPrice);
            }
            flavorEntities.add(complement);
          } else {
            complementsSubtotal = complementsSubtotal.add(compPrice.multiply(BigDecimal.valueOf(compQty)));
          }

          complementEntities.add(complement);
        }
      }

      if (isPizza && !flavorPrices.isEmpty()) {
        int maxAllowedFlavors = selectedSize != null && selectedSize.getMaxFlavors() != null && selectedSize.getMaxFlavors() > 0
            ? selectedSize.getMaxFlavors()
            : Integer.MAX_VALUE;
        if (flavorPrices.size() > maxAllowedFlavors) {
          throw new BusinessException(String.format(
              "Size '%s' of pizza '%s' allows at most %d flavor(s) (selected: %d)",
              selectedSize != null ? selectedSize.getName() : "default",
              menuItem.getName(), maxAllowedFlavors, flavorPrices.size()));
        }

        PizzaPricingRule rule = menuItem.getPizzaPricingRule() != null
            ? menuItem.getPizzaPricingRule()
            : PizzaPricingRule.HIGHEST_PRICE;
        if (rule == PizzaPricingRule.AVERAGE_PRICE) {
          BigDecimal sum = flavorPrices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
          unitPrice = sum.divide(BigDecimal.valueOf(flavorPrices.size()), 2, java.math.RoundingMode.HALF_UP);
        } else {
          unitPrice = flavorPrices.stream().max(BigDecimal::compareTo).orElse(unitPrice);
        }

        if (flavorEntities.size() > 1) {
          String fractionPrefix = "1/" + flavorEntities.size() + " ";
          for (OrderItemComplement flavorComp : flavorEntities) {
            flavorComp.setName(fractionPrefix + flavorComp.getName());
            flavorComp.setPrice(BigDecimal.ZERO);
          }
        } else {
          flavorEntities.get(0).setPrice(BigDecimal.ZERO);
        }
      }

      // Validate required and max complement group constraints
      if (menuItem.getComplementGroups() != null) {
        for (ComplementGroup group : menuItem.getComplementGroups()) {
          int selectedCount = selectedQtyByGroup.getOrDefault(group.getId(), 0);
          int minRequired = Boolean.TRUE.equals(group.getRequired())
              ? Math.max(1, group.getMinQuantity() != null ? group.getMinQuantity() : 1)
              : (group.getMinQuantity() != null ? group.getMinQuantity() : 0);

          if (selectedCount < minRequired) {
            throw new BusinessException(String.format(
                "Menu item '%s' requires at least %d option(s) for complement group '%s' (selected: %d)",
                menuItem.getName(), minRequired, group.getName(), selectedCount));
          }

          int effectiveMax = (isPizza && group.getGroupType() == ComplementGroupType.FLAVOR
              && selectedSize != null && selectedSize.getMaxFlavors() != null && selectedSize.getMaxFlavors() > 0)
              ? selectedSize.getMaxFlavors()
              : (group.getMaxQuantity() != null ? group.getMaxQuantity() : 0);

          if (effectiveMax > 0 && selectedCount > effectiveMax) {
            throw new BusinessException(String.format(
                "Menu item '%s' allows at most %d option(s) for complement group '%s' (selected: %d)",
                menuItem.getName(), effectiveMax, group.getName(), selectedCount));
          }
        }
      }

      BigDecimal singleItemTotal = unitPrice.add(complementsSubtotal);
      BigDecimal lineTotal = singleItemTotal.multiply(BigDecimal.valueOf(itemDTO.quantity()));
      calculatedSubtotal = calculatedSubtotal.add(lineTotal);

      String sanitizedNotes = itemDTO.notes() != null && !itemDTO.notes().isBlank()
          ? itemDTO.notes().trim()
          : null;

      OrderItem orderItem = OrderItem.builder()
          .order(order)
          .menuItem(menuItem)
          .size(selectedSize)
          .quantity(itemDTO.quantity())
          .unitPrice(unitPrice)
          .totalPrice(lineTotal)
          .notes(sanitizedNotes)
          .complements(new ArrayList<>())
          .build();

      for (OrderItemComplement complement : complementEntities) {
        complement.setOrderItem(orderItem);
        orderItem.getComplements().add(complement);
      }

      order.getItems().add(orderItem);
    }

    if (restaurant.getMinOrderValue() != null
        && restaurant.getMinOrderValue().compareTo(BigDecimal.ZERO) > 0
        && calculatedSubtotal.compareTo(restaurant.getMinOrderValue()) < 0) {
      throw new BusinessException(String.format(
          "O pedido mínimo deste restaurante é R$ %.2f (subtotal atual: R$ %.2f).",
          restaurant.getMinOrderValue(),
          calculatedSubtotal
      ));
    }

    order.setSubtotal(calculatedSubtotal);
    BigDecimal discountAmount = BigDecimal.ZERO;
    CouponService.AppliedCoupon appliedCoupon = null;
    if (dto.couponCode() != null && !dto.couponCode().isBlank() && couponService != null) {
      appliedCoupon = couponService.applyToOrder(
          dto.couponCode(),
          customer,
          restaurant,
          calculatedSubtotal,
          order.getDeliveryFee()
      );
      discountAmount = appliedCoupon.discountAmount();
      order.setCouponCode(appliedCoupon.coupon().getCode());
    }
    order.setDiscountAmount(discountAmount);
    BigDecimal finalTotal = calculatedSubtotal
        .add(order.getDeliveryFee())
        .subtract(discountAmount)
        .max(BigDecimal.ZERO);
    order.setTotal(finalTotal);

    if (paymentMethod == OrderPaymentMethod.CASH_ON_DELIVERY
        && dto.changeFor() != null
        && dto.changeFor().compareTo(finalTotal) < 0) {
      throw new BusinessException("O valor para troco deve ser maior ou igual ao total do pedido.");
    }

    Order savedOrder = orderRepository.save(order);
    if (appliedCoupon != null && couponService != null) {
      couponService.recordUsage(appliedCoupon.coupon(), customer, savedOrder, discountAmount);
    }
    log.info("Order successfully created with ID: {} for Customer: {} (paymentMethod={})",
        savedOrder.getId(), customer.getId(), paymentMethod);

    if (paymentMethod != OrderPaymentMethod.ONLINE && orderEventProducer != null) {
      orderEventProducer.publishStatusChanged(
          new OrderStatusChangedEvent(
              savedOrder.getId(),
              savedOrder.getRestaurant().getId(),
              savedOrder.getCustomer().getId(),
              OrderStatus.CREATED,
              OrderStatus.PAID,
              OffsetDateTime.now()
          )
      );
    }

    return toDTO(savedOrder);
  }

  @Transactional(readOnly = true)
  public OrderResponseDTO findById(UUID id) {
    Order order = orderRepository.findByIdWithDetails(id)
        .or(() -> orderRepository.findById(id))
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + id));
    return toDTO(order);
  }

  @Transactional(readOnly = true)
  public List<OrderResponseDTO> findAllByCustomerId(UUID customerId) {
    return orderRepository.findAllByCustomerIdOrderByCreatedAtDesc(customerId)
        .stream()
        .map(this::toDTO)
        .toList();
  }

  @Transactional(readOnly = true)
  public PageResponseDTO<OrderResponseDTO> findAllByCustomerIdPaged(UUID customerId, int page, int size) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(Math.max(1, size), 100);
    return PageResponseDTO.from(
        orderRepository
            .findAllByCustomerIdOrderByCreatedAtDesc(
                customerId,
                org.springframework.data.domain.PageRequest.of(safePage, safeSize)
            )
            .map(this::toDTO)
    );
  }

  @Transactional(readOnly = true)
  public List<OrderResponseDTO> findAllByRestaurantIdAndStatus(UUID restaurantId, OrderStatus status) {
    return orderRepository.findAllByRestaurantIdAndStatus(restaurantId, status)
        .stream()
        .map(this::toDTO)
        .toList();
  }

  @Transactional(readOnly = true)
  public PageResponseDTO<OrderResponseDTO> findAllByRestaurantIdAndStatusPaged(
      UUID restaurantId,
      OrderStatus status,
      int page,
      int size
  ) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(Math.max(1, size), 100);
    return PageResponseDTO.from(
        orderRepository
            .findAllByRestaurantIdAndStatusOrderByCreatedAtDesc(
                restaurantId,
                status,
                org.springframework.data.domain.PageRequest.of(safePage, safeSize)
            )
            .map(this::toDTO)
    );
  }

  @Transactional
  public OrderResponseDTO updateStatus(UUID id, OrderStatus newStatus) {
    Order order = orderRepository.findById(id)
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + id));

    OrderStatus currentStatus = order.getStatus();

    if (currentStatus == newStatus) {
      return toDTO(order);
    }

    validateStatusTransition(currentStatus, newStatus);

    order.setStatus(newStatus);
    Order updatedOrder = orderRepository.save(order);

    log.info("Order {} transitioned from {} to {}", id, currentStatus, newStatus);

    // Publish event to RabbitMQ
    OrderStatusChangedEvent event = new OrderStatusChangedEvent(
        order.getId(),
        order.getCustomer().getId(),
        order.getRestaurant().getId(),
        currentStatus,
        newStatus,
        OffsetDateTime.now()
    );
    orderEventProducer.publishStatusChanged(event);

    return toDTO(updatedOrder);
  }

  @Transactional
  public OrderResponseDTO cancelOrder(
      UUID orderId,
      String reason,
      String authenticatedEmail,
      boolean isAdmin
  ) {
    Order order = orderRepository.findByIdWithDetails(orderId)
        .orElseThrow(() -> new BusinessException("Order not found with ID: " + orderId));

    OrderStatus currentStatus = order.getStatus();
    if (currentStatus == OrderStatus.CANCELED) {
      throw new BusinessException("Este pedido já foi cancelado.");
    }
    if (currentStatus == OrderStatus.DELIVERED) {
      throw new BusinessException("Não é possível cancelar um pedido que já foi entregue.");
    }

    boolean isCustomer = authenticatedEmail != null
        && order.getCustomer() != null
        && order.getCustomer().getEmail() != null
        && order.getCustomer().getEmail().equalsIgnoreCase(authenticatedEmail);

    boolean isRestaurantOwner = authenticatedEmail != null
        && order.getRestaurant() != null
        && order.getRestaurant().getOwner() != null
        && order.getRestaurant().getOwner().getEmail() != null
        && order.getRestaurant().getOwner().getEmail().equalsIgnoreCase(authenticatedEmail);

    if (!isCustomer && !isRestaurantOwner && !isAdmin) {
      throw new AccessDeniedException("Você não tem permissão para cancelar este pedido.");
    }

    String resolvedReason;
    String cancelledBy;

    if (isRestaurantOwner || (isAdmin && !isCustomer)) {
      if (reason == null || reason.isBlank()) {
        throw new BusinessException("Informe o motivo do cancelamento.");
      }
      resolvedReason = reason.trim();
      cancelledBy = isRestaurantOwner ? "RESTAURANT" : "ADMIN";
    } else {
      // Customer cancellation rule: allowed only within 5 minutes and before READY/IN_ROUTE
      boolean allowedClientStatus = currentStatus == OrderStatus.CREATED
          || currentStatus == OrderStatus.PAID
          || currentStatus == OrderStatus.CONFIRMED
          || currentStatus == OrderStatus.PREPARING;

      if (!allowedClientStatus) {
        throw new BusinessException(
            "Não é mais possível cancelar pelo cliente pois o pedido já está em status '" + currentStatus + "'."
        );
      }

      OffsetDateTime createdAt = order.getCreatedAt();
      if (createdAt != null) {
        long elapsedSeconds = Duration.between(createdAt, OffsetDateTime.now()).getSeconds();
        if (elapsedSeconds > CLIENT_CANCEL_WINDOW_SECONDS) {
          throw new BusinessException(
              "O prazo de 5 minutos para cancelamento pelo cliente já expirou. Entre em contato com o restaurante."
          );
        }
      }

      resolvedReason = (reason != null && !reason.isBlank())
          ? reason.trim()
          : "Cancelado pelo cliente dentro do prazo de 5 minutos";
      cancelledBy = "CLIENT";
    }

    // Automatic Mercado Pago refund if paid (or cancel pending payment)
    if (paymentRefundService != null) {
      paymentRefundService.refundOrCancelOrderPayment(order);
    }

    // Restore stock for ordered sizes
    if (order.getItems() != null) {
      for (OrderItem item : order.getItems()) {
        if (item.getSize() != null && item.getSize().getStockQuantity() != null) {
          MenuItemSize size = item.getSize();
          size.setStockQuantity(size.getStockQuantity() + item.getQuantity());
          menuItemSizeRepository.save(size);
        }
      }
    }

    // Release coupon usage so customer/store quota is restored on cancellation
    if (couponService != null) {
      couponService.releaseUsageForCanceledOrder(order.getId());
    }

    order.setStatus(OrderStatus.CANCELED);
    order.setCancellationReason(resolvedReason);
    order.setCancelledBy(cancelledBy);
    order.setCancelledAt(OffsetDateTime.now());
    Order updatedOrder = orderRepository.save(order);

    log.info("Order {} cancelled by {} (reason: '{}')", orderId, cancelledBy, resolvedReason);

    OrderStatusChangedEvent event = new OrderStatusChangedEvent(
        order.getId(),
        order.getCustomer().getId(),
        order.getRestaurant().getId(),
        currentStatus,
        OrderStatus.CANCELED,
        OffsetDateTime.now()
    );
    orderEventProducer.publishStatusChanged(event);

    return toDTO(updatedOrder);
  }

  private void validateStatusTransition(OrderStatus from, OrderStatus to) {
    if (from == OrderStatus.DELIVERED || from == OrderStatus.CANCELED) {
      throw new BusinessException(String.format("Cannot transition order from finalized state '%s'", from));
    }

    boolean isValid = switch (from) {
      case CREATED -> to == OrderStatus.PAID || to == OrderStatus.CONFIRMED || to == OrderStatus.CANCELED;
      case PAID, CONFIRMED -> to == OrderStatus.PREPARING || to == OrderStatus.CANCELED;
      case PREPARING -> to == OrderStatus.READY || to == OrderStatus.CANCELED;
      case READY -> to == OrderStatus.IN_ROUTE || to == OrderStatus.CANCELED;
      case IN_ROUTE -> to == OrderStatus.DELIVERED || to == OrderStatus.CANCELED;
      case DELIVERED, CANCELED -> false;
    };

    if (!isValid) {
      throw new BusinessException(String.format("Invalid status transition from '%s' to '%s'", from, to));
    }
  }

  private OrderResponseDTO toDTO(Order order) {
    List<OrderItemResponseDTO> itemDTOs = order.getItems() != null
        ? order.getItems().stream().map(this::toItemDTO).toList()
        : List.of();

    return new OrderResponseDTO(
        order.getId(),
        order.getCustomer().getId(),
        order.getCustomer().getName(),
        order.getRestaurant().getId(),
        order.getRestaurant().getTradeName(),
        order.getStatus(),
        order.getSubtotal(),
        order.getDeliveryFee(),
        order.getTotal(),
        order.getDeliveryAddress(),
        order.getIdempotencyKey(),
        order.getCreatedAt(),
        order.getUpdatedAt(),
        itemDTOs,
        order.getCancellationReason(),
        order.getCancelledBy(),
        order.getCancelledAt(),
        order.getPaymentMethod() != null ? order.getPaymentMethod() : OrderPaymentMethod.ONLINE,
        order.getChangeFor(),
        order.getCouponCode(),
        order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO
    );
  }

  private OrderItemResponseDTO toItemDTO(OrderItem item) {
    List<OrderItemComplementResponseDTO> compDTOs = item.getComplements() != null
        ? item.getComplements().stream().map(this::toComplementDTO).toList()
        : List.of();

    return new OrderItemResponseDTO(
        item.getId(),
        item.getMenuItem().getId(),
        item.getMenuItem().getName(),
        item.getSize() != null ? item.getSize().getId() : null,
        item.getSize() != null ? item.getSize().getName() : null,
        item.getQuantity(),
        item.getUnitPrice(),
        item.getTotalPrice(),
        compDTOs,
        item.getNotes()
    );
  }

  private OrderItemComplementResponseDTO toComplementDTO(OrderItemComplement comp) {
    return new OrderItemComplementResponseDTO(
        comp.getId(),
        comp.getComplementItem().getId(),
        comp.getName(),
        comp.getPrice(),
        comp.getQuantity()
    );
  }
}
