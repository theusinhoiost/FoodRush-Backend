package com.foodrush.api.service;

import com.foodrush.api.dto.request.CouponRequestDTO;
import com.foodrush.api.dto.request.CouponValidateRequestDTO;
import com.foodrush.api.dto.response.CouponResponseDTO;
import com.foodrush.api.dto.response.CouponValidateResponseDTO;
import com.foodrush.api.enums.CouponDiscountType;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Coupon;
import com.foodrush.api.model.CouponUsage;
import com.foodrush.api.model.Order;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.CouponRepository;
import com.foodrush.api.repository.CouponUsageRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponService {

  private final CouponRepository couponRepository;
  private final CouponUsageRepository couponUsageRepository;
  private final RestaurantRepository restaurantRepository;
  private final UserRepository userRepository;

  public record AppliedCoupon(Coupon coupon, BigDecimal discountAmount) {}

  @Transactional
  public CouponResponseDTO create(CouponRequestDTO dto, String authenticatedEmail, boolean isAdmin) {
    String normalizedCode = dto.code().trim().toUpperCase(Locale.ROOT);
    if (couponRepository.existsByCodeIgnoreCase(normalizedCode)) {
      throw new BusinessException("Já existe um cupom cadastrado com o código '" + normalizedCode + "'.");
    }

    Restaurant restaurant = null;
    if (dto.restaurantId() == null) {
      if (!isAdmin) {
        throw new AccessDeniedException("Apenas administradores podem criar cupons globais da plataforma.");
      }
    } else {
      restaurant = restaurantRepository.findById(dto.restaurantId())
          .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));
      validateRestaurantAccess(restaurant, authenticatedEmail, isAdmin);
    }

    BigDecimal discountValue = dto.discountValue() != null ? dto.discountValue() : BigDecimal.ZERO;
    if (dto.discountType() == CouponDiscountType.PERCENTAGE) {
      if (discountValue.compareTo(BigDecimal.ONE) < 0 || discountValue.compareTo(new BigDecimal("100")) > 0) {
        throw new BusinessException("Cupons percentuais devem ter desconto entre 1% e 100%.");
      }
    } else if (dto.discountType() == CouponDiscountType.FIXED) {
      if (discountValue.compareTo(BigDecimal.ZERO) <= 0) {
        throw new BusinessException("Cupons de valor fixo devem ter desconto maior que zero.");
      }
    } else {
      discountValue = BigDecimal.ZERO;
    }

    if (dto.startsAt() != null && dto.expiresAt() != null && dto.expiresAt().isBefore(dto.startsAt())) {
      throw new BusinessException("A data de expiração deve ser posterior à data de início.");
    }

    Coupon coupon = new Coupon();
    coupon.setCode(normalizedCode);
    coupon.setDescription(dto.description() != null ? dto.description().trim() : null);
    coupon.setRestaurant(restaurant);
    coupon.setDiscountType(dto.discountType());
    coupon.setDiscountValue(discountValue);
    coupon.setMaxDiscount(dto.discountType() == CouponDiscountType.PERCENTAGE ? dto.maxDiscount() : null);
    coupon.setMinOrderValue(dto.minOrderValue() != null ? dto.minOrderValue() : BigDecimal.ZERO);
    coupon.setMaxUses(dto.maxUses());
    coupon.setCurrentUses(0);
    coupon.setMaxUsesPerUser(dto.maxUsesPerUser() != null && dto.maxUsesPerUser() > 0 ? dto.maxUsesPerUser() : 1);
    coupon.setStartsAt(dto.startsAt());
    coupon.setExpiresAt(dto.expiresAt());
    coupon.setActive(true);

    Coupon saved = couponRepository.save(coupon);
    log.info("Cupom '{}' criado (scope={}, type={}, value={}) por {}",
        saved.getCode(), restaurant == null ? "PLATFORM" : restaurant.getId(),
        saved.getDiscountType(), saved.getDiscountValue(), authenticatedEmail);
    return toDTO(saved);
  }

  @Transactional(readOnly = true)
  public List<CouponResponseDTO> listForRestaurant(UUID restaurantId, String authenticatedEmail, boolean isAdmin) {
    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));
    validateRestaurantAccess(restaurant, authenticatedEmail, isAdmin);
    return couponRepository.findAllByRestaurantIdOrderByCreatedAtDesc(restaurantId)
        .stream()
        .map(this::toDTO)
        .toList();
  }

  @Transactional(readOnly = true)
  public List<CouponResponseDTO> listAllForAdmin() {
    return couponRepository.findAllWithRestaurantOrderByCreatedAtDesc()
        .stream()
        .map(this::toDTO)
        .toList();
  }

  @Transactional
  public CouponResponseDTO toggleActive(UUID couponId, String authenticatedEmail, boolean isAdmin) {
    Coupon coupon = couponRepository.findById(couponId)
        .orElseThrow(() -> new BusinessException("Cupom não encontrado."));
    validateCouponAccess(coupon, authenticatedEmail, isAdmin);
    coupon.setActive(!Boolean.TRUE.equals(coupon.getActive()));
    return toDTO(couponRepository.save(coupon));
  }

  @Transactional
  public void delete(UUID couponId, String authenticatedEmail, boolean isAdmin) {
    Coupon coupon = couponRepository.findById(couponId)
        .orElseThrow(() -> new BusinessException("Cupom não encontrado."));
    validateCouponAccess(coupon, authenticatedEmail, isAdmin);
    couponRepository.delete(coupon);
  }

  @Transactional(readOnly = true)
  public CouponValidateResponseDTO validatePreview(CouponValidateRequestDTO dto, String authenticatedEmail) {
    String normalized = dto.code().trim().toUpperCase(Locale.ROOT);
    Coupon coupon = couponRepository.findByCodeIgnoreCase(normalized)
        .orElseThrow(() -> new BusinessException("Cupom '" + normalized + "' não encontrado."));

    User user = userRepository.findByEmail(authenticatedEmail).orElse(null);
    BigDecimal deliveryFee = dto.deliveryFee() != null ? dto.deliveryFee() : BigDecimal.ZERO;

    validateEligibility(coupon, user != null ? user.getId() : null, dto.restaurantId(), dto.subtotal());
    BigDecimal discount = calculateDiscount(coupon, dto.subtotal(), deliveryFee);
    BigDecimal finalTotal = dto.subtotal().add(deliveryFee).subtract(discount).max(BigDecimal.ZERO);

    String scope = coupon.getRestaurant() == null ? "PLATFORM" : "RESTAURANT";
    return new CouponValidateResponseDTO(
        true,
        coupon.getCode(),
        coupon.getDescription(),
        scope,
        coupon.getDiscountType(),
        discount,
        finalTotal,
        "Cupom aplicado com sucesso!"
    );
  }

  /**
   * Locks the coupon row (FOR UPDATE), validates all constraints, computes exact discount,
   * and increments currentUses inside the caller's order creation transaction.
   */
  @Transactional
  public AppliedCoupon applyToOrder(
      String rawCode,
      User customer,
      Restaurant restaurant,
      BigDecimal subtotal,
      BigDecimal deliveryFee
  ) {
    String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
    Coupon coupon = couponRepository.findByCodeWithPessimisticLock(normalized)
        .orElseThrow(() -> new BusinessException("Cupom '" + normalized + "' não encontrado."));

    validateEligibility(coupon, customer.getId(), restaurant.getId(), subtotal);
    BigDecimal discount = calculateDiscount(coupon, subtotal, deliveryFee);

    coupon.setCurrentUses((coupon.getCurrentUses() != null ? coupon.getCurrentUses() : 0) + 1);
    couponRepository.save(coupon);
    return new AppliedCoupon(coupon, discount);
  }

  @Transactional
  public void recordUsage(Coupon coupon, User customer, Order order, BigDecimal discountApplied) {
    CouponUsage usage = new CouponUsage();
    usage.setCoupon(coupon);
    usage.setUser(customer);
    usage.setOrder(order);
    usage.setDiscountApplied(discountApplied);
    couponUsageRepository.save(usage);
  }

  @Transactional
  public void releaseUsageForCanceledOrder(UUID orderId) {
    couponUsageRepository.findByOrderId(orderId).ifPresent(usage -> {
      Coupon coupon = usage.getCoupon();
      if (coupon != null && coupon.getCurrentUses() != null && coupon.getCurrentUses() > 0) {
        coupon.setCurrentUses(coupon.getCurrentUses() - 1);
        couponRepository.save(coupon);
      }
      couponUsageRepository.delete(usage);
      log.info("Uso do cupom '{}' liberado após cancelamento do pedido {}",
          coupon != null ? coupon.getCode() : "?", orderId);
    });
  }

  private void validateEligibility(Coupon coupon, UUID userId, UUID restaurantId, BigDecimal subtotal) {
    if (!Boolean.TRUE.equals(coupon.getActive())) {
      throw new BusinessException("Este cupom está inativo no momento.");
    }

    OffsetDateTime now = OffsetDateTime.now();
    if (coupon.getStartsAt() != null && now.isBefore(coupon.getStartsAt())) {
      throw new BusinessException("Este cupom ainda não está disponível para uso.");
    }
    if (coupon.getExpiresAt() != null && now.isAfter(coupon.getExpiresAt())) {
      throw new BusinessException("Este cupom expirou.");
    }

    if (coupon.getRestaurant() != null && !coupon.getRestaurant().getId().equals(restaurantId)) {
      throw new BusinessException("Este cupom é válido apenas para o restaurante " + coupon.getRestaurant().getTradeName() + ".");
    }

    BigDecimal minOrder = coupon.getMinOrderValue() != null ? coupon.getMinOrderValue() : BigDecimal.ZERO;
    if (subtotal.compareTo(minOrder) < 0) {
      throw new BusinessException(String.format(
          "Pedido mínimo de R$ %.2f para usar o cupom '%s'.",
          minOrder, coupon.getCode()));
    }

    int currentUses = coupon.getCurrentUses() != null ? coupon.getCurrentUses() : 0;
    if (coupon.getMaxUses() != null && currentUses >= coupon.getMaxUses()) {
      throw new BusinessException("Este cupom atingiu o limite máximo de utilizações.");
    }

    if (userId != null) {
      int maxPerUser = coupon.getMaxUsesPerUser() != null ? coupon.getMaxUsesPerUser() : 1;
      long userUses = couponUsageRepository.countByCouponIdAndUserId(coupon.getId(), userId);
      if (userUses >= maxPerUser) {
        throw new BusinessException("Você já atingiu o limite de uso deste cupom.");
      }
    }
  }

  BigDecimal calculateDiscount(Coupon coupon, BigDecimal subtotal, BigDecimal deliveryFee) {
    BigDecimal discount;
    if (coupon.getDiscountType() == CouponDiscountType.FREE_DELIVERY) {
      discount = deliveryFee != null ? deliveryFee : BigDecimal.ZERO;
    } else if (coupon.getDiscountType() == CouponDiscountType.PERCENTAGE) {
      discount = subtotal
          .multiply(coupon.getDiscountValue())
          .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
      if (coupon.getMaxDiscount() != null && discount.compareTo(coupon.getMaxDiscount()) > 0) {
        discount = coupon.getMaxDiscount();
      }
      if (discount.compareTo(subtotal) > 0) {
        discount = subtotal;
      }
    } else {
      discount = coupon.getDiscountValue().min(subtotal);
    }
    return discount.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
  }

  private void validateCouponAccess(Coupon coupon, String email, boolean isAdmin) {
    if (coupon.getRestaurant() == null) {
      if (!isAdmin) {
        throw new AccessDeniedException("Apenas administradores podem gerenciar cupons globais.");
      }
      return;
    }
    validateRestaurantAccess(coupon.getRestaurant(), email, isAdmin);
  }

  private void validateRestaurantAccess(Restaurant restaurant, String email, boolean isAdmin) {
    if (isAdmin) return;
    if (email == null || email.isBlank() || restaurant.getOwner() == null
        || !email.equalsIgnoreCase(restaurant.getOwner().getEmail())) {
      throw new AccessDeniedException("Você não tem permissão para gerenciar cupons deste restaurante.");
    }
  }

  private CouponResponseDTO toDTO(Coupon c) {
    boolean isGlobal = c.getRestaurant() == null;
    return new CouponResponseDTO(
        c.getId(),
        c.getCode(),
        c.getDescription(),
        isGlobal ? "PLATFORM" : "RESTAURANT",
        isGlobal ? null : c.getRestaurant().getId(),
        isGlobal ? "Plataforma FoodRush (Global)" : c.getRestaurant().getTradeName(),
        c.getDiscountType(),
        c.getDiscountValue(),
        c.getMaxDiscount(),
        c.getMinOrderValue(),
        c.getMaxUses(),
        c.getCurrentUses(),
        c.getMaxUsesPerUser(),
        c.getStartsAt(),
        c.getExpiresAt(),
        c.getActive(),
        c.getCreatedAt()
    );
  }
}
