package com.foodrush.api.repository;

import com.foodrush.api.model.UserAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAddressRepository extends JpaRepository<UserAddress, UUID> {
  List<UserAddress> findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(UUID userId);
  Optional<UserAddress> findByIdAndUserId(UUID id, UUID userId);
}
