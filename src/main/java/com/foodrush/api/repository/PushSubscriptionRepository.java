package com.foodrush.api.repository;

import com.foodrush.api.model.PushSubscription;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {
  List<PushSubscription> findAllByUserId(UUID userId);

  Optional<PushSubscription> findByEndpoint(String endpoint);

  void deleteByEndpointAndUserId(String endpoint, UUID userId);
}
