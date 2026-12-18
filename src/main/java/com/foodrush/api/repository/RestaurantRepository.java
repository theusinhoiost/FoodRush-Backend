package com.foodrush.api.repository;

import com.foodrush.api.model.Restaurant;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RestaurantRepository extends JpaRepository<Restaurant, UUID> {
  @Override
  @EntityGraph(attributePaths = { "owner", "address" })
  List<Restaurant> findAll();

  @Override
  @EntityGraph(attributePaths = { "owner", "address" })
  Page<Restaurant> findAll(Pageable pageable);

  @Override
  @EntityGraph(attributePaths = { "owner", "address" })
  Optional<Restaurant> findById(UUID id);

  Optional<Restaurant> findByCnpj(String cnpj);

  boolean existsByCnpj(String cnpj);

  boolean existsByPhone(String phone);

  List<Restaurant> findAllByIsOpenTrue();

  List<Restaurant> findAllByOwnerId(UUID ownerId);

  long countByIsOpen(Boolean isOpen);

  long countByMpConnectedTrue();

  @Query(
    value = """
      SELECT r.*
      FROM restaurants r
      WHERE r.latitude BETWEEN :minLat AND :maxLat
        AND r.longitude BETWEEN :minLon AND :maxLon
        AND (
          6371.0 * acos(
            LEAST(1.0, GREATEST(-1.0,
              cos(radians(:lat)) * cos(radians(r.latitude)) *
              cos(radians(r.longitude) - radians(:lon)) +
              sin(radians(:lat)) * sin(radians(r.latitude))
            ))
          )
        ) <= :radiusKm
      ORDER BY (
        6371.0 * acos(
          LEAST(1.0, GREATEST(-1.0,
            cos(radians(:lat)) * cos(radians(r.latitude)) *
            cos(radians(r.longitude) - radians(:lon)) +
            sin(radians(:lat)) * sin(radians(r.latitude))
          ))
        )
      ) ASC
      """,
    nativeQuery = true
  )
  List<Restaurant> findNearbyRestaurants(
    @Param("lat") double lat,
    @Param("lon") double lon,
    @Param("radiusKm") double radiusKm,
    @Param("minLat") double minLat,
    @Param("maxLat") double maxLat,
    @Param("minLon") double minLon,
    @Param("maxLon") double maxLon
  );
}
