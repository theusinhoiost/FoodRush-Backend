package com.foodrush.api.model;

import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.SubscriptionStatus;
import com.foodrush.api.security.EncryptedStringConverter;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "restaurants")
@Getter
@Setter
@EqualsAndHashCode(of = "id")
public class Restaurant {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id", updatable = false, nullable = false)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "owner_id", nullable = false)
  private User owner;

  @Column(name = "trade_name", length = 120, nullable = false)
  private String tradeName;

  @Column(name = "cnpj", length = 14, nullable = false, unique = true)
  private String cnpj;

  @Column(name = "phone", length = 20, nullable = false)
  private String phone;

  @Column(
    name = "base_delivery_fee",
    precision = 10,
    scale = 2,
    nullable = false
  )
  private BigDecimal baseDeliveryFee;

  @Column(
    name = "fee_per_km",
    precision = 10,
    scale = 2,
    nullable = false
  )
  private BigDecimal feePerKm = new BigDecimal("1.50");

  @Column(name = "max_delivery_radius_km", precision = 6, scale = 2)
  private BigDecimal maxDeliveryRadiusKm;

  @Column(
    name = "min_order_value",
    precision = 10,
    scale = 2,
    nullable = false
  )
  private BigDecimal minOrderValue = BigDecimal.ZERO;

  @Column(name = "latitude", precision = 9, scale = 6, nullable = false)
  private BigDecimal latitude;

  @Column(name = "longitude", precision = 9, scale = 6, nullable = false)
  private BigDecimal longitude;

  @OneToOne(
    fetch = FetchType.LAZY,
    cascade = CascadeType.ALL,
    orphanRemoval = true
  )
  @JoinColumn(name = "address_id")
  private Address address;

  @Column(name = "is_open", nullable = false)
  private Boolean isOpen = false;

  @Column(name = "auto_schedule_enabled", nullable = false)
  private Boolean autoScheduleEnabled = false;

  @Column(name = "commission_rate", precision = 5, scale = 2, nullable = false)
  private BigDecimal commissionRate = new BigDecimal("10.00");

  @Enumerated(EnumType.STRING)
  @Column(name = "billing_model", length = 20, nullable = false)
  private BillingModel billingModel = BillingModel.COMMISSION;

  @Column(name = "monthly_fee", precision = 10, scale = 2, nullable = false)
  private BigDecimal monthlyFee = new BigDecimal("99.90");

  @Enumerated(EnumType.STRING)
  @Column(name = "subscription_status", length = 20, nullable = false)
  private SubscriptionStatus subscriptionStatus = SubscriptionStatus.ACTIVE;

  @Column(name = "subscription_expires_at")
  private OffsetDateTime subscriptionExpiresAt;

  @Column(name = "mp_collector_id", length = 100)
  private String mpCollectorId;

  @Convert(converter = EncryptedStringConverter.class)
  @Column(name = "mp_access_token", columnDefinition = "TEXT")
  private String mpAccessToken;

  @Convert(converter = EncryptedStringConverter.class)
  @Column(name = "mp_refresh_token", columnDefinition = "TEXT")
  private String mpRefreshToken;

  @Column(name = "mp_connected", nullable = false)
  private Boolean mpConnected = false;

  @Column(name = "mp_connected_at")
  private java.time.OffsetDateTime mpConnectedAt;

  @Column(name = "image_key", length = 255)
  private String imageKey;

  @Column(name = "banner_key", length = 255)
  private String bannerKey;

  @OneToMany(
    mappedBy = "restaurant",
    cascade = CascadeType.ALL,
    orphanRemoval = true
  )
  private List<MenuItem> menuItems = new ArrayList<>();

  public Restaurant() {}

  @Builder
  public Restaurant(
    UUID id,
    User owner,
    String tradeName,
    String cnpj,
    String phone,
    BigDecimal baseDeliveryFee,
    BigDecimal feePerKm,
    BigDecimal maxDeliveryRadiusKm,
    BigDecimal minOrderValue,
    BigDecimal latitude,
    BigDecimal longitude,
    Address address,
    Boolean isOpen,
    Boolean autoScheduleEnabled,
    BigDecimal commissionRate,
    BillingModel billingModel,
    BigDecimal monthlyFee,
    SubscriptionStatus subscriptionStatus,
    OffsetDateTime subscriptionExpiresAt,
    String mpCollectorId,
    String mpAccessToken,
    String mpRefreshToken,
    Boolean mpConnected,
    java.time.OffsetDateTime mpConnectedAt,
    String imageKey,
    String bannerKey,
    List<MenuItem> menuItems
  ) {
    this.id = id;
    this.owner = owner;
    this.tradeName = tradeName;
    this.cnpj = cnpj;
    this.phone = phone;
    this.baseDeliveryFee = baseDeliveryFee;
    this.feePerKm = feePerKm != null ? feePerKm : new BigDecimal("1.50");
    this.maxDeliveryRadiusKm = maxDeliveryRadiusKm;
    this.minOrderValue = minOrderValue != null ? minOrderValue : BigDecimal.ZERO;
    this.latitude = latitude;
    this.longitude = longitude;
    this.address = address;
    this.isOpen = isOpen != null ? isOpen : false;
    this.autoScheduleEnabled = autoScheduleEnabled != null ? autoScheduleEnabled : false;
    this.commissionRate = commissionRate != null ? commissionRate : new BigDecimal("10.00");
    this.billingModel = billingModel != null ? billingModel : BillingModel.COMMISSION;
    this.monthlyFee = monthlyFee != null ? monthlyFee : new BigDecimal("99.90");
    this.subscriptionStatus = subscriptionStatus != null ? subscriptionStatus : SubscriptionStatus.ACTIVE;
    this.subscriptionExpiresAt = subscriptionExpiresAt;
    this.mpCollectorId = mpCollectorId;
    this.mpAccessToken = mpAccessToken;
    this.mpRefreshToken = mpRefreshToken;
    this.mpConnected = mpConnected != null ? mpConnected : false;
    this.mpConnectedAt = mpConnectedAt;
    this.imageKey = imageKey;
    this.bannerKey = bannerKey;
    this.menuItems = menuItems != null ? menuItems : new ArrayList<>();
  }

  public boolean isMercadoPagoConnected() {
    return Boolean.TRUE.equals(this.mpConnected);
  }

  public boolean hasMercadoPagoSplitReady() {
    return Boolean.TRUE.equals(this.mpConnected)
        && this.mpAccessToken != null
        && !this.mpAccessToken.isBlank();
  }

  public boolean isInActiveTrial() {
    return this.subscriptionStatus == SubscriptionStatus.TRIAL
        && this.subscriptionExpiresAt != null
        && this.subscriptionExpiresAt.isAfter(OffsetDateTime.now());
  }

  public long getTrialDaysRemaining() {
    if (!isInActiveTrial()) {
      return 0L;
    }
    long seconds = Duration.between(OffsetDateTime.now(), this.subscriptionExpiresAt).getSeconds();
    if (seconds <= 0) {
      return 0L;
    }
    return (long) Math.ceil(seconds / 86400.0);
  }

  public boolean isCommissionFree() {
    return isInActiveTrial() || this.billingModel == BillingModel.SUBSCRIPTION;
  }

  public static class RestaurantBuilder {

    public RestaurantBuilder() {}
  }
}
