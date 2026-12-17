package com.foodrush.api.model;

import com.foodrush.api.enums.CouponDiscountType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "coupons")
@Getter
@Setter
@EqualsAndHashCode(of = "id")
public class Coupon {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id", updatable = false, nullable = false)
  private UUID id;

  @Column(name = "code", length = 40, nullable = false, unique = true)
  private String code;

  @Column(name = "description", length = 200)
  private String description;

  /**
   * Null means global platform coupon (created by ADMIN); non-null means store-specific coupon.
   */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "restaurant_id")
  private Restaurant restaurant;

  @Enumerated(EnumType.STRING)
  @Column(name = "discount_type", length = 20, nullable = false)
  private CouponDiscountType discountType;

  @Column(name = "discount_value", precision = 10, scale = 2, nullable = false)
  private BigDecimal discountValue = BigDecimal.ZERO;

  @Column(name = "max_discount", precision = 10, scale = 2)
  private BigDecimal maxDiscount;

  @Column(name = "min_order_value", precision = 10, scale = 2, nullable = false)
  private BigDecimal minOrderValue = BigDecimal.ZERO;

  @Column(name = "max_uses")
  private Integer maxUses;

  @Column(name = "current_uses", nullable = false)
  private Integer currentUses = 0;

  @Column(name = "max_uses_per_user", nullable = false)
  private Integer maxUsesPerUser = 1;

  @Column(name = "starts_at")
  private OffsetDateTime startsAt;

  @Column(name = "expires_at")
  private OffsetDateTime expiresAt;

  @Column(name = "active", nullable = false)
  private Boolean active = true;

  @Column(name = "created_at", nullable = false, updatable = false)
  private OffsetDateTime createdAt;

  @PrePersist
  protected void onCreate() {
    if (this.createdAt == null) {
      this.createdAt = OffsetDateTime.now();
    }
    if (this.currentUses == null) {
      this.currentUses = 0;
    }
    if (this.maxUsesPerUser == null || this.maxUsesPerUser < 1) {
      this.maxUsesPerUser = 1;
    }
    if (this.active == null) {
      this.active = true;
    }
    if (this.minOrderValue == null) {
      this.minOrderValue = BigDecimal.ZERO;
    }
    if (this.discountValue == null) {
      this.discountValue = BigDecimal.ZERO;
    }
  }
}
