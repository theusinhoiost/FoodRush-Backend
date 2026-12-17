package com.foodrush.api.repository;

import com.foodrush.api.model.CouponUsage;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CouponUsageRepository extends JpaRepository<CouponUsage, UUID> {

  long countByCouponIdAndUserId(UUID couponId, UUID userId);

  Optional<CouponUsage> findByOrderId(UUID orderId);
}
