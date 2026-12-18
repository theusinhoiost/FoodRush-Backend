package com.foodrush.api.service;

import com.foodrush.api.dto.request.RestaurantPatchRequestDTO;
import com.foodrush.api.dto.request.RestaurantRequestDTO;
import com.foodrush.api.dto.response.PageResponseDTO;
import com.foodrush.api.dto.response.RestaurantResponseDTO;
import com.foodrush.api.enums.BillingModel;
import com.foodrush.api.enums.SubscriptionStatus;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Address;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class RestaurantService {

  private static final String STORAGE_FOLDER = "restaurants";
  private static final String BANNER_STORAGE_FOLDER = "restaurant-banners";

  private final RestaurantRepository restaurantRepository;
  private final UserRepository userRepository;
  private final GeocodingService geocodingService;
  private final StorageService storageService;
  private RestaurantScheduleService restaurantScheduleService;

  public RestaurantService(
    RestaurantRepository restaurantRepository,
    UserRepository userRepository,
    GeocodingService geocodingService,
    StorageService storageService
  ) {
    this.restaurantRepository = restaurantRepository;
    this.userRepository = userRepository;
    this.geocodingService = geocodingService;
    this.storageService = storageService;
  }

  @Autowired(required = false)
  public void setRestaurantScheduleService(RestaurantScheduleService restaurantScheduleService) {
    this.restaurantScheduleService = restaurantScheduleService;
  }

  public RestaurantResponseDTO create(RestaurantRequestDTO dto) {
    return create(dto, null);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO create(RestaurantRequestDTO dto, String authenticatedEmail) {
    if (restaurantRepository.existsByCnpj(dto.cnpj())) {
      throw new BusinessException(
        "Já existe um restaurante cadastrado com este CNPJ."
      );
    }
    if (restaurantRepository.existsByPhone(dto.phone())) {
      throw new BusinessException(
        "Já existe um restaurante cadastrado com este telefone."
      );
    }
    User owner = userRepository
      .findById(dto.ownerId())
      .orElseThrow(() ->
        new BusinessException(
          "Proprietário (User) não encontrado com o ID informado."
        )
      );

    if (authenticatedEmail != null && !authenticatedEmail.isBlank() && !isAdmin()) {
      if (!owner.getEmail().equalsIgnoreCase(authenticatedEmail)) {
        throw new AccessDeniedException(
          "Você só pode cadastrar um restaurante para o seu próprio usuário."
        );
      }
    }

    Address resolvedAddress = geocodingService.resolveAddress(dto.address());

    Restaurant restaurant = Restaurant.builder()
      .owner(owner)
      .tradeName(dto.tradeName())
      .cnpj(dto.cnpj())
      .phone(dto.phone())
      .baseDeliveryFee(dto.baseDeliveryFee())
      .feePerKm(dto.feePerKm() != null ? dto.feePerKm() : new BigDecimal("1.50"))
      .maxDeliveryRadiusKm(dto.maxDeliveryRadiusKm())
      .minOrderValue(dto.minOrderValue() != null ? dto.minOrderValue() : BigDecimal.ZERO)
      .latitude(resolvedAddress.getLatitude())
      .longitude(resolvedAddress.getLongitude())
      .address(resolvedAddress)
      .isOpen(false)
      .billingModel(BillingModel.COMMISSION)
      .monthlyFee(new BigDecimal("99.90"))
      .subscriptionStatus(SubscriptionStatus.TRIAL)
      .subscriptionExpiresAt(OffsetDateTime.now().plusDays(30))
      .build();

    Restaurant savedRestaurant = restaurantRepository.save(restaurant);
    return toDTO(savedRestaurant);
  }

  @Cacheable(value = "restaurants")
  @Transactional(readOnly = true)
  public List<RestaurantResponseDTO> findAll() {
    return restaurantRepository
      .findAll()
      .stream()
      .map(this::toDTO)
      .collect(Collectors.toList());
  }

  @Transactional(readOnly = true)
  public PageResponseDTO<RestaurantResponseDTO> findAllPaged(int page, int size) {
    int safePage = Math.max(0, page);
    int safeSize = Math.min(Math.max(1, size), 100);
    return PageResponseDTO.from(
      restaurantRepository
        .findAll(
          org.springframework.data.domain.PageRequest.of(
            safePage,
            safeSize,
            org.springframework.data.domain.Sort.by("tradeName").ascending()
          )
        )
        .map(this::toDTO)
    );
  }

  @Cacheable(value = "restaurants", key = "#id")
  @Transactional(readOnly = true)
  public RestaurantResponseDTO findById(UUID id) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));
    return toDTO(restaurant);
  }

  public RestaurantResponseDTO toggleOpenStatus(UUID id) {
    return toggleOpenStatus(id, null);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO toggleOpenStatus(UUID id, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    boolean opening = !Boolean.TRUE.equals(restaurant.getIsOpen());
    restaurant.setIsOpen(opening);
    Restaurant updated = restaurantRepository.save(restaurant);
    return toDTO(updated);
  }

  public RestaurantResponseDTO update(UUID id, RestaurantRequestDTO dto) {
    return update(id, dto, null);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO update(UUID id, RestaurantRequestDTO dto, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    if (authenticatedEmail != null && !authenticatedEmail.isBlank() && !isAdmin()) {
      if (restaurant.getOwner() != null && !restaurant.getOwner().getId().equals(dto.ownerId())) {
        throw new AccessDeniedException(
          "Apenas administradores podem transferir a propriedade do restaurante."
        );
      }
    }

    if (
      !restaurant.getCnpj().equals(dto.cnpj()) &&
      restaurantRepository.existsByCnpj(dto.cnpj())
    ) {
      throw new BusinessException(
        "Já existe outro restaurante cadastrado com este CNPJ."
      );
    }

    User owner = userRepository
      .findById(dto.ownerId())
      .orElseThrow(() ->
        new BusinessException(
          "Proprietário (User) não encontrado com o ID informado."
        )
      );

    Address resolvedAddress = geocodingService.resolveAddress(dto.address());

    restaurant.setOwner(owner);
    restaurant.setTradeName(dto.tradeName());
    restaurant.setCnpj(dto.cnpj());
    restaurant.setPhone(dto.phone());
    restaurant.setBaseDeliveryFee(dto.baseDeliveryFee());
    if (dto.feePerKm() != null) {
      restaurant.setFeePerKm(dto.feePerKm());
    }
    restaurant.setMaxDeliveryRadiusKm(dto.maxDeliveryRadiusKm());
    if (dto.minOrderValue() != null) {
      restaurant.setMinOrderValue(dto.minOrderValue());
    }
    restaurant.setLatitude(resolvedAddress.getLatitude());
    restaurant.setLongitude(resolvedAddress.getLongitude());
    restaurant.setAddress(resolvedAddress);

    Restaurant updatedRestaurant = restaurantRepository.save(restaurant);
    return toDTO(updatedRestaurant);
  }

  public RestaurantResponseDTO patch(UUID id, RestaurantPatchRequestDTO dto) {
    return patch(id, dto, null);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO patch(UUID id, RestaurantPatchRequestDTO dto, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    if (dto.ownerId() != null && authenticatedEmail != null && !authenticatedEmail.isBlank() && !isAdmin()) {
      if (restaurant.getOwner() != null && !restaurant.getOwner().getId().equals(dto.ownerId())) {
        throw new AccessDeniedException(
          "Apenas administradores podem transferir a propriedade do restaurante."
        );
      }
    }

    if (dto.tradeName() != null) {
      restaurant.setTradeName(dto.tradeName());
    }

    if (dto.cnpj() != null) {
      if (
        !restaurant.getCnpj().equals(dto.cnpj()) &&
        restaurantRepository.existsByCnpj(dto.cnpj())
      ) {
        throw new BusinessException(
          "Já existe outro restaurante cadastrado com este CNPJ."
        );
      }
      restaurant.setCnpj(dto.cnpj());
    }

    if (dto.phone() != null) {
      if (
        !restaurant.getPhone().equals(dto.phone()) &&
        restaurantRepository.existsByPhone(dto.phone())
      ) {
        throw new BusinessException(
          "Já existe outro restaurante cadastrado com este telefone."
        );
      }
      restaurant.setPhone(dto.phone());
    }

    if (dto.ownerId() != null) {
      User owner = userRepository
        .findById(dto.ownerId())
        .orElseThrow(() ->
          new BusinessException(
            "Proprietário (User) não encontrado com o ID informado."
          )
        );
      restaurant.setOwner(owner);
    }

    if (dto.baseDeliveryFee() != null) {
      restaurant.setBaseDeliveryFee(dto.baseDeliveryFee());
    }

    if (dto.feePerKm() != null) {
      restaurant.setFeePerKm(dto.feePerKm());
    }

    if (dto.maxDeliveryRadiusKm() != null) {
      restaurant.setMaxDeliveryRadiusKm(dto.maxDeliveryRadiusKm());
    }

    if (dto.minOrderValue() != null) {
      restaurant.setMinOrderValue(dto.minOrderValue());
    }

    if (dto.address() != null) {
      Address resolvedAddress = geocodingService.resolveAddress(dto.address());
      restaurant.setLatitude(resolvedAddress.getLatitude());
      restaurant.setLongitude(resolvedAddress.getLongitude());
      restaurant.setAddress(resolvedAddress);
    }

    if (dto.isOpen() != null) {
      restaurant.setIsOpen(dto.isOpen());
    }

    Restaurant updatedRestaurant = restaurantRepository.save(restaurant);
    return toDTO(updatedRestaurant);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO uploadImage(
    UUID id,
    MultipartFile file,
    String authenticatedEmail
  ) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    String previousKey = restaurant.getImageKey();
    String newKey = storageService.uploadImage(STORAGE_FOLDER, restaurant.getId(), file);

    restaurant.setImageKey(newKey);
    Restaurant updatedRestaurant = restaurantRepository.save(restaurant);

    if (previousKey != null && !previousKey.isBlank()) {
      storageService.delete(previousKey);
    }

    return toDTO(updatedRestaurant);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public void deleteImage(UUID id, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    String previousKey = restaurant.getImageKey();
    if (previousKey != null && !previousKey.isBlank()) {
      restaurant.setImageKey(null);
      restaurantRepository.save(restaurant);
      storageService.delete(previousKey);
    }
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public RestaurantResponseDTO uploadBanner(
    UUID id,
    MultipartFile file,
    String authenticatedEmail
  ) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    String previousKey = restaurant.getBannerKey();
    String newKey = storageService.uploadImage(BANNER_STORAGE_FOLDER, restaurant.getId(), file);

    restaurant.setBannerKey(newKey);
    Restaurant updatedRestaurant = restaurantRepository.save(restaurant);

    if (previousKey != null && !previousKey.isBlank()) {
      storageService.delete(previousKey);
    }

    return toDTO(updatedRestaurant);
  }

  @CacheEvict(value = "restaurants", allEntries = true)
  @Transactional
  public void deleteBanner(UUID id, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository
      .findById(id)
      .orElseThrow(() -> new BusinessException("Restaurante não encontrado."));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    String previousKey = restaurant.getBannerKey();
    if (previousKey != null && !previousKey.isBlank()) {
      restaurant.setBannerKey(null);
      restaurantRepository.save(restaurant);
      storageService.delete(previousKey);
    }
  }

  private RestaurantResponseDTO toDTO(Restaurant restaurant) {
    String imageUrl = storageService != null
      ? storageService.generatePresignedUrl(restaurant.getImageKey())
      : null;
    String bannerUrl = storageService != null
      ? storageService.generatePresignedUrl(restaurant.getBannerKey())
      : null;

    if (restaurantScheduleService != null) {
      var eval = restaurantScheduleService.evaluateOpenStatus(restaurant);
      return RestaurantResponseDTO.fromEntity(restaurant, imageUrl, bannerUrl, eval.open(), eval.closedReason());
    }
    return RestaurantResponseDTO.fromEntity(restaurant, imageUrl, bannerUrl);
  }

  private void validateRestaurantOwnership(Restaurant restaurant, String authenticatedEmail) {
    if (isAdmin()) {
      return;
    }

    if (authenticatedEmail == null || authenticatedEmail.isBlank()) {
      throw new AccessDeniedException(
        "Você não possui permissão para modificar as informações deste restaurante."
      );
    }

    User owner = restaurant.getOwner();
    boolean isOwner = owner != null
        && owner.getEmail() != null
        && owner.getEmail().equalsIgnoreCase(authenticatedEmail);

    if (!isOwner) {
      throw new AccessDeniedException(
        "Você não possui permissão para modificar as informações deste restaurante."
      );
    }
  }

  private boolean isAdmin() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getAuthorities().stream()
      .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
  }
}
