package com.foodrush.api.repository;

import com.foodrush.api.enums.InvoiceStatus;
import com.foodrush.api.model.RestaurantInvoice;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantInvoiceRepository extends JpaRepository<RestaurantInvoice, UUID> {
  List<RestaurantInvoice> findByRestaurantIdOrderByCreatedAtDesc(UUID restaurantId);
  Optional<RestaurantInvoice> findFirstByRestaurantIdAndReferenceMonthAndStatus(
      UUID restaurantId,
      String referenceMonth,
      InvoiceStatus status
  );
  Optional<RestaurantInvoice> findByMpPaymentId(String mpPaymentId);
}
