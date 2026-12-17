package com.foodrush.api.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "coupon_usages")
@Getter
@Setter
@EqualsAndHashCode(of = "id")
public class CouponUsage {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id", updatable = false, nullable = false)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "coupon_id", nullable = false)
  private Coupon coupon;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false)
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "order_id", nullable = false)
  private Order order;

  @Column(name = "discount_applied", precision = 10, scale = 2, nullable = false)
  private BigDecimal discountApplied;

  @Column(name = "used_at", nullable = false, updatable = false)
  private OffsetDateTime usedAt;

  @PrePersist
  protected void onCreate() {
    if (this.usedAt == null) {
      this.usedAt = OffsetDateTime.now();
    }
  }
}
