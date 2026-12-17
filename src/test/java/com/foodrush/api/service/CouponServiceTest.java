package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodrush.api.dto.request.CouponRequestDTO;
import com.foodrush.api.dto.response.CouponResponseDTO;
import com.foodrush.api.enums.CouponDiscountType;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Coupon;
import com.foodrush.api.model.CouponUsage;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.CouponRepository;
import com.foodrush.api.repository.CouponUsageRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class CouponServiceTest {

  @Mock private CouponRepository couponRepository;
  @Mock private CouponUsageRepository couponUsageRepository;
  @Mock private RestaurantRepository restaurantRepository;
  @Mock private UserRepository userRepository;

  private CouponService couponService;
  private User owner;
  private User customer;
  private Restaurant restaurant;

  @BeforeEach
  void setUp() {
    couponService = new CouponService(
        couponRepository, couponUsageRepository, restaurantRepository, userRepository
    );

    owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setEmail("restaurante@foodrush.com");

    customer = new User();
    customer.setId(UUID.randomUUID());
    customer.setEmail("cliente@foodrush.com");

    restaurant = new Restaurant();
    restaurant.setId(UUID.randomUUID());
    restaurant.setTradeName("FoodRush Burger");
    restaurant.setOwner(owner);
  }

  @Test
  @DisplayName("Should allow ADMIN to create a global platform coupon (restaurantId = null)")
  void shouldAllowAdminToCreateGlobalCoupon() {
    when(couponRepository.existsByCodeIgnoreCase("BEMVINDO15")).thenReturn(false);
    when(couponRepository.save(any(Coupon.class))).thenAnswer(inv -> {
      Coupon c = inv.getArgument(0);
      c.setId(UUID.randomUUID());
      return c;
    });

    CouponRequestDTO dto = new CouponRequestDTO(
        "bemvindo15",
        "15% OFF global",
        null,
        CouponDiscountType.PERCENTAGE,
        new BigDecimal("15.00"),
        new BigDecimal("25.00"),
        new BigDecimal("30.00"),
        100,
        1,
        null,
        OffsetDateTime.now().plusDays(30)
    );

    CouponResponseDTO res = couponService.create(dto, "admin@foodrush.com", true);

    assertThat(res.code()).isEqualTo("BEMVINDO15");
    assertThat(res.scope()).isEqualTo("PLATFORM");
    assertThat(res.restaurantId()).isNull();
  }

  @Test
  @DisplayName("Should forbid RESTAURANT role from creating a global platform coupon")
  void shouldForbidNonAdminFromCreatingGlobalCoupon() {
    when(couponRepository.existsByCodeIgnoreCase("GLOBAL50")).thenReturn(false);

    CouponRequestDTO dto = new CouponRequestDTO(
        "GLOBAL50", "Tentativa global", null,
        CouponDiscountType.FIXED, new BigDecimal("50.00"), null,
        BigDecimal.ZERO, 10, 1, null, null
    );

    assertThatThrownBy(() -> couponService.create(dto, owner.getEmail(), false))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  @DisplayName("Should apply PERCENTAGE coupon with maxDiscount cap and increment currentUses")
  void shouldApplyPercentageCouponWithCap() {
    Coupon coupon = new Coupon();
    coupon.setId(UUID.randomUUID());
    coupon.setCode("FOODRUSH10");
    coupon.setDiscountType(CouponDiscountType.PERCENTAGE);
    coupon.setDiscountValue(new BigDecimal("10.00"));
    coupon.setMaxDiscount(new BigDecimal("20.00"));
    coupon.setMinOrderValue(new BigDecimal("25.00"));
    coupon.setMaxUses(50);
    coupon.setCurrentUses(4);
    coupon.setMaxUsesPerUser(2);
    coupon.setActive(true);

    when(couponRepository.findByCodeWithPessimisticLock("FOODRUSH10")).thenReturn(Optional.of(coupon));
    when(couponUsageRepository.countByCouponIdAndUserId(coupon.getId(), customer.getId())).thenReturn(0L);

    CouponService.AppliedCoupon applied = couponService.applyToOrder(
        "foodrush10", customer, restaurant, new BigDecimal("300.00"), new BigDecimal("8.00")
    );

    // 10% of 300 = 30.00, capped at maxDiscount = 20.00
    assertThat(applied.discountAmount()).isEqualByComparingTo("20.00");
    assertThat(coupon.getCurrentUses()).isEqualTo(5);
    verify(couponRepository, times(1)).save(coupon);
  }

  @Test
  @DisplayName("Should reject coupon when customer already reached maxUsesPerUser")
  void shouldRejectWhenUserExceededLimit() {
    Coupon coupon = new Coupon();
    coupon.setId(UUID.randomUUID());
    coupon.setCode("ONCEONLY");
    coupon.setDiscountType(CouponDiscountType.FIXED);
    coupon.setDiscountValue(new BigDecimal("10.00"));
    coupon.setMinOrderValue(BigDecimal.ZERO);
    coupon.setMaxUsesPerUser(1);
    coupon.setActive(true);

    when(couponRepository.findByCodeWithPessimisticLock("ONCEONLY")).thenReturn(Optional.of(coupon));
    when(couponUsageRepository.countByCouponIdAndUserId(coupon.getId(), customer.getId())).thenReturn(1L);

    assertThatThrownBy(() -> couponService.applyToOrder(
        "ONCEONLY", customer, restaurant, new BigDecimal("50.00"), new BigDecimal("6.00")
    ))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("limite de uso");
  }

  @Test
  @DisplayName("Should apply FREE_DELIVERY coupon equal to delivery fee and restore usage on cancel")
  void shouldApplyFreeDeliveryAndReleaseOnCancel() {
    Coupon coupon = new Coupon();
    coupon.setId(UUID.randomUUID());
    coupon.setCode("FRETEZERO");
    coupon.setRestaurant(restaurant);
    coupon.setDiscountType(CouponDiscountType.FREE_DELIVERY);
    coupon.setDiscountValue(BigDecimal.ZERO);
    coupon.setMinOrderValue(BigDecimal.ZERO);
    coupon.setCurrentUses(1);
    coupon.setActive(true);

    assertThat(couponService.calculateDiscount(coupon, new BigDecimal("50.00"), new BigDecimal("9.50")))
        .isEqualByComparingTo("9.50");

    UUID orderId = UUID.randomUUID();
    CouponUsage usage = new CouponUsage();
    usage.setId(UUID.randomUUID());
    usage.setCoupon(coupon);
    when(couponUsageRepository.findByOrderId(orderId)).thenReturn(Optional.of(usage));

    couponService.releaseUsageForCanceledOrder(orderId);

    assertThat(coupon.getCurrentUses()).isZero();
    verify(couponUsageRepository, times(1)).delete(usage);
  }
}
