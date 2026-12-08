package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.request.AdminUpdateBillingRequestDTO;
import com.foodrush.api.dto.response.AdminRestaurantResponseDTO;
import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.InvoiceStatus;
import com.foodrush.api.enums.SubscriptionStatus;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.RestaurantInvoice;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.OrderRepository;
import com.foodrush.api.repository.RestaurantInvoiceRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RestaurantBillingAndTrialTest {

  @Mock
  private RestaurantRepository restaurantRepository;

  @Mock
  private UserRepository userRepository;

  @Mock
  private OrderRepository orderRepository;

  @Mock
  private RestaurantInvoiceRepository invoiceRepository;

  private AdminService adminService;
  private RestaurantSubscriptionService subscriptionService;

  private Restaurant restaurant;

  @BeforeEach
  void setUp() {
    adminService = new AdminService(restaurantRepository, userRepository, orderRepository);
    subscriptionService = new RestaurantSubscriptionService(restaurantRepository, invoiceRepository);

    User owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setName("Carlos");
    owner.setEmail("restaurante@foodrush.com");

    restaurant = Restaurant.builder()
        .id(UUID.randomUUID())
        .owner(owner)
        .tradeName("Burger Rush")
        .cnpj("48555407000133")
        .phone("11988881111")
        .baseDeliveryFee(new BigDecimal("6.90"))
        .commissionRate(new BigDecimal("10.00"))
        .billingModel(BillingModel.COMMISSION)
        .monthlyFee(new BigDecimal("99.90"))
        .subscriptionStatus(SubscriptionStatus.TRIAL)
        .subscriptionExpiresAt(OffsetDateTime.now().plusDays(15))
        .build();
  }

  @Test
  void restaurantTrialHelper_calculatesDaysAndCommissionFreeCorrectly() {
    assertTrue(restaurant.isInActiveTrial());
    assertTrue(restaurant.getTrialDaysRemaining() >= 15);
    assertTrue(restaurant.isCommissionFree());

    restaurant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
    restaurant.setBillingModel(BillingModel.COMMISSION);
    assertFalse(restaurant.isInActiveTrial());
    assertEquals(0L, restaurant.getTrialDaysRemaining());
    assertFalse(restaurant.isCommissionFree());

    restaurant.setBillingModel(BillingModel.SUBSCRIPTION);
    assertTrue(restaurant.isCommissionFree());
  }

  @Test
  void adminExtendTrial_adds30DaysFromCurrentExpiryWhenStillActive() {
    OffsetDateTime before = restaurant.getSubscriptionExpiresAt();
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
    when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> inv.getArgument(0));

    AdminRestaurantResponseDTO dto = adminService.extendTrial(restaurant.getId(), 30);

    assertTrue(dto.inActiveTrial());
    assertEquals(SubscriptionStatus.TRIAL, dto.subscriptionStatus());
    assertTrue(dto.trialDaysRemaining() >= 45);
    assertTrue(dto.subscriptionExpiresAt().isAfter(before.plusDays(29)));
  }

  @Test
  void adminUpdateBilling_switchesToSubscriptionAndUpdatesMonthlyFee() {
    when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
    when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> inv.getArgument(0));

    AdminUpdateBillingRequestDTO req = new AdminUpdateBillingRequestDTO(
        BillingModel.SUBSCRIPTION,
        new BigDecimal("0.00"),
        new BigDecimal("129.90"),
        SubscriptionStatus.ACTIVE
    );

    AdminRestaurantResponseDTO dto = adminService.updateBilling(restaurant.getId(), req);

    assertEquals(BillingModel.SUBSCRIPTION, dto.billingModel());
    assertEquals(new BigDecimal("129.90"), dto.monthlyFee());
    assertEquals(SubscriptionStatus.ACTIVE, dto.subscriptionStatus());
  }

  @Test
  void confirmInvoicePayment_activatesSubscriptionFor30Days() {
    UUID invoiceId = UUID.randomUUID();
    RestaurantInvoice invoice = RestaurantInvoice.builder()
        .id(invoiceId)
        .restaurant(restaurant)
        .referenceMonth("2026-12")
        .amount(new BigDecimal("99.90"))
        .status(InvoiceStatus.PENDING)
        .dueDate(OffsetDateTime.now().plusDays(3))
        .build();

    when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(invoice));
    when(invoiceRepository.save(any(RestaurantInvoice.class))).thenAnswer(inv -> inv.getArgument(0));
    when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(inv -> inv.getArgument(0));

    boolean handled = subscriptionService.confirmInvoicePaymentByExternalRef(
        "SUB:" + invoiceId,
        "mp-pay-999",
        "approved"
    );

    assertTrue(handled);
    assertEquals(InvoiceStatus.PAID, invoice.getStatus());
    assertNotNull(invoice.getPaidAt());
    assertEquals(BillingModel.SUBSCRIPTION, restaurant.getBillingModel());
    assertEquals(SubscriptionStatus.ACTIVE, restaurant.getSubscriptionStatus());
    assertTrue(restaurant.getSubscriptionExpiresAt().isAfter(OffsetDateTime.now().plusDays(40)));
  }
}
