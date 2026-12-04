package com.foodrush.api.repository;

import com.foodrush.api.model.RestaurantOperatingHour;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantOperatingHourRepository
    extends JpaRepository<RestaurantOperatingHour, UUID> {

  List<RestaurantOperatingHour> findAllByRestaurantId(UUID restaurantId);

  void deleteAllByRestaurantId(UUID restaurantId);
}
