package com.foodrush.api.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.*;

@Entity
@Table(name = "menu_item_sizes")
@Getter
@Setter
@EqualsAndHashCode(of = "id")
public class MenuItemSize {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id", updatable = false, nullable = false)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "menu_item_id", nullable = false)
  private MenuItem menuItem;

  @Column(name = "name", length = 50, nullable = false)
  private String name;

  @Column(name = "price", precision = 10, scale = 2, nullable = false)
  private BigDecimal price;

  @Column(name = "stock_quantity", nullable = false)
  private Integer stockQuantity = 0;

  @Column(name = "initial_stock", nullable = false)
  private Integer initialStock = 0;

  @Column(name = "low_stock_alert_percent", nullable = false)
  private Integer lowStockAlertPercent = 20;

  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  @Column(name = "available", nullable = false)
  private Boolean available = true;

  @Column(name = "max_flavors", nullable = false)
  private Integer maxFlavors = 1;

  @Column(name = "slices")
  private Integer slices;

  public MenuItemSize() {}

  @Builder
  public MenuItemSize(
    UUID id,
    MenuItem menuItem,
    String name,
    BigDecimal price,
    Integer stockQuantity,
    Integer initialStock,
    Integer lowStockAlertPercent,
    Long version,
    Boolean available,
    Integer maxFlavors,
    Integer slices
  ) {
    this.id = id;
    this.menuItem = menuItem;
    this.name = name;
    this.price = price;
    this.stockQuantity = stockQuantity != null ? stockQuantity : 0;
    this.initialStock = initialStock != null && initialStock > 0
        ? initialStock
        : Math.max(this.stockQuantity, 1);
    this.lowStockAlertPercent = lowStockAlertPercent != null ? lowStockAlertPercent : 20;
    this.version = version;
    this.available = available != null ? available : true;
    this.maxFlavors = maxFlavors != null && maxFlavors > 0 ? maxFlavors : 1;
    this.slices = slices;
  }

  public int getStockPercent() {
    int ref = (this.initialStock != null && this.initialStock > 0)
        ? this.initialStock
        : Math.max(this.stockQuantity != null ? this.stockQuantity : 0, 1);
    int qty = this.stockQuantity != null ? Math.max(this.stockQuantity, 0) : 0;
    return (int) Math.min(100, Math.round((qty * 100.0) / ref));
  }

  public boolean isLowStock() {
    int qty = this.stockQuantity != null ? this.stockQuantity : 0;
    if (qty <= 0) {
      return true;
    }
    int threshold = this.lowStockAlertPercent != null ? this.lowStockAlertPercent : 20;
    return getStockPercent() <= threshold;
  }

  public static class MenuItemSizeBuilder {

    public MenuItemSizeBuilder() {}
  }
}
