package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.request.OrderCreateRequestDTO;
import com.foodrush.api.dto.request.OrderItemRequestDTO;
import com.foodrush.api.dto.response.OrderResponseDTO;
import com.foodrush.api.enums.OrderPaymentMethod;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.MenuItem;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.producer.OrderEventProducer;
import com.foodrush.api.repository.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderPayOnDeliveryTest {

  @Mock private OrderRepository orderRepository;
  @Mock private UserRepository userRepository;
  @Mock private RestaurantRepository restaurantRepository;
  @Mock private MenuItemRepository menuItemRepository;
  @Mock private MenuItemSizeRepository menuItemSizeRepository;
  @Mock private ComplementItemRepository complementItemRepository;
  @Mock private OrderEventProducer orderEventProducer;
  @Mock private DeliveryCalculationService deliveryCalculationService;
  @Mock private PaymentRefundService paymentRefundService;

  @InjectMocks
  private OrderService orderService;

  private User customer;
  private Restaurant restaurant;
  private MenuItem dish;

  @BeforeEach
  void setUp() {
    customer = new User();
    customer.setId(UUID.randomUUID());
    customer.setName("Matheus Cliente");
    customer.setEmail("cliente@foodrush.com");

    restaurant = Restaurant.builder()
        .id(UUID.randomUUID())
        .tradeName("Burger Rush")
        .isOpen(true)
        .mpConnected(false) // Not connected to MP — pay-on-delivery should STILL work!
        .baseDeliveryFee(new BigDecimal("5.00"))
        .build();

    dish = new MenuItem();
    dish.setId(UUID.randomUUID());
    dish.setRestaurant(restaurant);
    dish.setName("Smash Burger");
    dish.setBasePrice(new BigDecimal("30.00"));
    dish.setAvailable(true);
  }

  @Test
  void create_cashOnDelivery_succeedsWithoutMercadoPagoAndStartsAsPaid() {
    when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
    when(menuItemRepository.findById(dish.getId())).thenReturn(Optional.of(dish));
    when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
      Order o = inv.getArgument(0);
      o.setId(UUID.randomUUID());
      return o;
    });

    OrderCreateRequestDTO dto = new OrderCreateRequestDTO(
        customer.getId(),
        restaurant.getId(),
        "Rua Principal, 100",
        null,
        List.of(new OrderItemRequestDTO(dish.getId(), null, 1, null)),
        OrderPaymentMethod.CASH_ON_DELIVERY,
        new BigDecimal("50.00")
    );

    OrderResponseDTO res = orderService.create(dto);

    assertEquals(OrderStatus.PAID, res.status());
    assertEquals(OrderPaymentMethod.CASH_ON_DELIVERY, res.paymentMethod());
    assertEquals(new BigDecimal("50.00"), res.changeFor());
    assertEquals(new BigDecimal("35.00"), res.total());
    verify(orderEventProducer).publishStatusChanged(any());
  }

  @Test
  void create_cashOnDelivery_rejectsChangeLowerThanTotal() {
    when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
    when(menuItemRepository.findById(dish.getId())).thenReturn(Optional.of(dish));

    OrderCreateRequestDTO dto = new OrderCreateRequestDTO(
        customer.getId(),
        restaurant.getId(),
        "Rua Principal, 100",
        null,
        List.of(new OrderItemRequestDTO(dish.getId(), null, 1, null)),
        OrderPaymentMethod.CASH_ON_DELIVERY,
        new BigDecimal("20.00")
    );

    BusinessException ex = assertThrows(BusinessException.class, () -> orderService.create(dto));
    assertTrue(ex.getMessage().contains("troco"));
    verify(orderRepository, never()).save(any());
  }
}
