package com.foodrush.api.repository;

import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.model.Order;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {
  Optional<Order> findByIdempotencyKey(String idempotencyKey);

  boolean existsByIdempotencyKey(String idempotencyKey);

  List<Order> findAllByCustomerIdOrderByCreatedAtDesc(UUID customerId);

  Page<Order> findAllByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);

  List<Order> findAllByRestaurantIdAndStatus(
    UUID restaurantId,
    OrderStatus status
  );

  Page<Order> findAllByRestaurantIdAndStatusOrderByCreatedAtDesc(
    UUID restaurantId,
    OrderStatus status,
    Pageable pageable
  );

  @Query(
    "SELECT DISTINCT o FROM Order o " +
      "LEFT JOIN FETCH o.customer " +
      "LEFT JOIN FETCH o.restaurant " +
      "LEFT JOIN FETCH o.items i " +
      "LEFT JOIN FETCH i.menuItem " +
      "LEFT JOIN FETCH i.size " +
      "WHERE o.id = :id"
  )
  Optional<Order> findByIdWithDetails(@Param("id") UUID id);

  long countByStatus(OrderStatus status);

  @Query("SELECT COALESCE(SUM(o.total), 0) FROM Order o WHERE o.status != com.foodrush.api.enums.OrderStatus.CANCELED")
  BigDecimal sumGrossVolume();

  @Query(
    "SELECT COALESCE(SUM(o.total * COALESCE(r.commissionRate, 10.00) / 100.0), 0) " +
    "FROM Order o JOIN o.restaurant r " +
    "WHERE o.status != com.foodrush.api.enums.OrderStatus.CANCELED " +
    "AND o.status != com.foodrush.api.enums.OrderStatus.CREATED"
  )
  BigDecimal sumPlatformCommissionFees();
}
