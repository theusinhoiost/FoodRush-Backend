package com.foodrush.api.repository;

import com.foodrush.api.model.RestaurantClosure;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestaurantClosureRepository
    extends JpaRepository<RestaurantClosure, UUID> {

  List<RestaurantClosure> findAllByRestaurantIdOrderByStartDateAsc(UUID restaurantId);

  Optional<RestaurantClosure> findByIdAndRestaurantId(UUID id, UUID restaurantId);
}
