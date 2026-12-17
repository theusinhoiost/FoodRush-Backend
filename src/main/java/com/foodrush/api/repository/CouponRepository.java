package com.foodrush.api.repository;

import com.foodrush.api.model.Coupon;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponRepository extends JpaRepository<Coupon, UUID> {

  Optional<Coupon> findByCodeIgnoreCase(String code);

  boolean existsByCodeIgnoreCase(String code);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT c FROM Coupon c LEFT JOIN FETCH c.restaurant WHERE UPPER(c.code) = UPPER(:code)")
  Optional<Coupon> findByCodeWithPessimisticLock(@Param("code") String code);

  @Query("SELECT c FROM Coupon c LEFT JOIN FETCH c.restaurant WHERE c.restaurant.id = :restaurantId ORDER BY c.createdAt DESC")
  List<Coupon> findAllByRestaurantIdOrderByCreatedAtDesc(@Param("restaurantId") UUID restaurantId);

  @Query("SELECT c FROM Coupon c LEFT JOIN FETCH c.restaurant ORDER BY c.createdAt DESC")
  List<Coupon> findAllWithRestaurantOrderByCreatedAtDesc();
}
