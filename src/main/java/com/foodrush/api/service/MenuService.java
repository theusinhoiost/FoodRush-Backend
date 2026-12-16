package com.foodrush.api.service;

import com.foodrush.api.dto.request.ComplementGroupRequestDTO;
import com.foodrush.api.dto.request.ComplementItemRequestDTO;
import com.foodrush.api.dto.request.MenuItemRequestDTO;
import com.foodrush.api.dto.request.MenuItemSizeRequestDTO;
import com.foodrush.api.dto.request.MenuItemSizeStockUpdateRequestDTO;
import com.foodrush.api.dto.response.ComplementGroupDetailDTO;
import com.foodrush.api.dto.response.ComplementItemDetailDTO;
import com.foodrush.api.dto.response.MenuItemResponseDTO;
import com.foodrush.api.dto.response.MenuItemSizeDetailDTO;
import com.foodrush.api.enums.ComplementGroupType;
import com.foodrush.api.enums.MenuCategory;
import com.foodrush.api.enums.PizzaPricingRule;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.*;
import com.foodrush.api.repository.MenuItemRepository;
import com.foodrush.api.repository.MenuItemSizeRepository;
import com.foodrush.api.repository.RestaurantRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class MenuService {

  private static final String STORAGE_FOLDER = "menu-items";

  private final MenuItemRepository menuItemRepository;
  private final MenuItemSizeRepository menuItemSizeRepository;
  private final RestaurantRepository restaurantRepository;
  private final StorageService storageService;

  @Cacheable(value = "restaurant_menu", key = "#restaurantId")
  @Transactional(readOnly = true)
  public List<MenuItemResponseDTO> findMenuByRestaurant(UUID restaurantId) {
    if (!restaurantRepository.existsById(restaurantId)) {
      throw new BusinessException("Restaurant not found with ID: " + restaurantId);
    }

    return menuItemRepository.findAllByRestaurantIdAndAvailableTrue(restaurantId)
        .stream()
        .map(this::loadFullMenuItem)
        .map(this::toDTO)
        .toList();
  }

  @Transactional(readOnly = true)
  public MenuItemResponseDTO findById(UUID id) {
    MenuItem item = menuItemRepository.findById(id)
        .filter(m -> Boolean.TRUE.equals(m.getAvailable()))
        .map(this::loadFullMenuItem)
        .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + id));
    return toDTO(item);
  }

  private MenuItem loadFullMenuItem(MenuItem item) {
    // Carrega tamanhos e complementos em passos separados para evitar MultipleBagFetchException
    MenuItem withSizes = menuItemRepository.findByIdWithSizes(item.getId()).orElse(item);
    return menuItemRepository.findByIdWithComplements(item.getId()).orElse(withSizes);
  }

  @CacheEvict(value = "restaurant_menu", key = "#restaurantId")
  @Transactional
  public MenuItemResponseDTO create(UUID restaurantId, MenuItemRequestDTO dto, String authenticatedEmail) {
    Restaurant restaurant = restaurantRepository.findById(restaurantId)
        .orElseThrow(() -> new BusinessException("Restaurant not found with ID: " + restaurantId));

    validateRestaurantOwnership(restaurant, authenticatedEmail);

    MenuCategory category = dto.category() != null ? dto.category() : MenuCategory.MAIN;
    PizzaPricingRule pricingRule = dto.pizzaPricingRule() != null
        ? dto.pizzaPricingRule()
        : PizzaPricingRule.HIGHEST_PRICE;
    boolean alcoholic = Boolean.TRUE.equals(dto.alcoholic()) && category == MenuCategory.DRINK;

    MenuItem menuItem = MenuItem.builder()
        .restaurant(restaurant)
        .name(dto.name())
        .description(dto.description())
        .basePrice(dto.basePrice())
        .available(dto.available() != null ? dto.available() : true)
        .category(category)
        .pizzaPricingRule(pricingRule)
        .alcoholic(alcoholic)
        .sizes(new ArrayList<>())
        .complementGroups(new ArrayList<>())
        .build();

    if (dto.sizes() != null) {
      for (MenuItemSizeRequestDTO sizeDTO : dto.sizes()) {
        int qty = sizeDTO.stockQuantity() != null ? sizeDTO.stockQuantity() : 0;
        int initialStock = sizeDTO.initialStock() != null && sizeDTO.initialStock() > 0
            ? sizeDTO.initialStock()
            : Math.max(qty, 1);
        int alertPercent = sizeDTO.lowStockAlertPercent() != null ? sizeDTO.lowStockAlertPercent() : 20;
        int maxFlavors = sizeDTO.maxFlavors() != null && sizeDTO.maxFlavors() > 0 ? sizeDTO.maxFlavors() : 1;
        MenuItemSize size = MenuItemSize.builder()
            .menuItem(menuItem)
            .name(sizeDTO.name())
            .price(sizeDTO.price())
            .stockQuantity(qty)
            .initialStock(initialStock)
            .lowStockAlertPercent(alertPercent)
            .available(sizeDTO.available() != null ? sizeDTO.available() : true)
            .maxFlavors(maxFlavors)
            .slices(sizeDTO.slices())
            .build();
        menuItem.getSizes().add(size);
      }
    }

    if (dto.complementGroups() != null) {
      for (ComplementGroupRequestDTO groupDTO : dto.complementGroups()) {
        ComplementGroupType groupType = groupDTO.groupType() != null
            ? groupDTO.groupType()
            : ComplementGroupType.STANDARD;
        ComplementGroup group = ComplementGroup.builder()
            .menuItem(menuItem)
            .name(groupDTO.name())
            .required(groupDTO.required() != null ? groupDTO.required() : false)
            .minQuantity(groupDTO.minQuantity() != null ? groupDTO.minQuantity() : 0)
            .maxQuantity(groupDTO.maxQuantity() != null ? groupDTO.maxQuantity() : 1)
            .groupType(groupType)
            .items(new ArrayList<>())
            .build();

        if (groupDTO.items() != null) {
          for (ComplementItemRequestDTO compDTO : groupDTO.items()) {
            ComplementItem compItem = ComplementItem.builder()
                .group(group)
                .name(compDTO.name())
                .price(compDTO.price())
                .available(compDTO.available() != null ? compDTO.available() : true)
                .build();
            group.getItems().add(compItem);
          }
        }
        menuItem.getComplementGroups().add(group);
      }
    }

    MenuItem saved = menuItemRepository.save(menuItem);
    return toDTO(saved);
  }

  @CacheEvict(value = "restaurant_menu", allEntries = true)
  @Transactional
  public MenuItemResponseDTO toggleAvailability(UUID id, String authenticatedEmail) {
    MenuItem item = menuItemRepository.findById(id)
        .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + id));

    validateRestaurantOwnership(item.getRestaurant(), authenticatedEmail);

    item.setAvailable(!Boolean.TRUE.equals(item.getAvailable()));
    MenuItem updated = menuItemRepository.save(item);
    return toDTO(updated);
  }

  @CacheEvict(value = "restaurant_menu", allEntries = true)
  @Transactional
  public void delete(UUID id, String authenticatedEmail) {
    MenuItem item = menuItemRepository.findById(id)
        .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + id));

    validateRestaurantOwnership(item.getRestaurant(), authenticatedEmail);

    String previousKey = item.getImageKey();
    menuItemRepository.delete(item);
    if (storageService != null && previousKey != null && !previousKey.isBlank()) {
      storageService.delete(previousKey);
    }
  }

  @CacheEvict(value = "restaurant_menu", allEntries = true)
  @Transactional
  public MenuItemResponseDTO uploadImage(UUID id, MultipartFile file, String authenticatedEmail) {
    MenuItem item = menuItemRepository.findById(id)
        .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + id));

    validateRestaurantOwnership(item.getRestaurant(), authenticatedEmail);

    String previousKey = item.getImageKey();
    String newKey = storageService.uploadImage(STORAGE_FOLDER, item.getId(), file);

    item.setImageKey(newKey);
    MenuItem updated = menuItemRepository.save(item);

    if (previousKey != null && !previousKey.isBlank()) {
      storageService.delete(previousKey);
    }

    return toDTO(loadFullMenuItem(updated));
  }

  @CacheEvict(value = "restaurant_menu", allEntries = true)
  @Transactional
  public void deleteImage(UUID id, String authenticatedEmail) {
    MenuItem item = menuItemRepository.findById(id)
        .orElseThrow(() -> new BusinessException("Menu item not found with ID: " + id));

    validateRestaurantOwnership(item.getRestaurant(), authenticatedEmail);

    String previousKey = item.getImageKey();
    if (previousKey != null && !previousKey.isBlank()) {
      item.setImageKey(null);
      menuItemRepository.save(item);
      storageService.delete(previousKey);
    }
  }

  private void validateRestaurantOwnership(Restaurant restaurant, String authenticatedEmail) {
    org.springframework.security.core.Authentication auth =
        org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
    boolean isAdmin = auth != null && auth.getAuthorities().stream()
        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    if (isAdmin) {
      return;
    }

    if (authenticatedEmail == null || authenticatedEmail.isBlank()) {
      throw new org.springframework.security.access.AccessDeniedException(
          "Você não possui permissão para modificar o cardápio deste restaurante."
      );
    }

    User owner = restaurant.getOwner();
    boolean isOwner = owner != null
        && owner.getEmail() != null
        && owner.getEmail().equalsIgnoreCase(authenticatedEmail);

    if (!isOwner) {
      throw new org.springframework.security.access.AccessDeniedException(
          "Você não possui permissão para modificar o cardápio deste restaurante."
      );
    }
  }

  @CacheEvict(value = "restaurant_menu", allEntries = true)
  @Transactional
  public MenuItemSizeDetailDTO updateSizeStock(
      UUID sizeId,
      MenuItemSizeStockUpdateRequestDTO dto,
      String authenticatedEmail
  ) {
    MenuItemSize size = menuItemSizeRepository.findById(sizeId)
        .orElseThrow(() -> new BusinessException("Menu item size not found with ID: " + sizeId));

    validateRestaurantOwnership(size.getMenuItem().getRestaurant(), authenticatedEmail);

    size.setStockQuantity(dto.stockQuantity());
    if (dto.initialStock() != null && dto.initialStock() > 0) {
      size.setInitialStock(dto.initialStock());
    } else if (size.getInitialStock() == null || dto.stockQuantity() > size.getInitialStock()) {
      size.setInitialStock(Math.max(dto.stockQuantity(), 1));
    }
    if (dto.lowStockAlertPercent() != null) {
      size.setLowStockAlertPercent(dto.lowStockAlertPercent());
    }

    MenuItemSize saved = menuItemSizeRepository.save(size);
    return toSizeDTO(saved);
  }

  private MenuItemSizeDetailDTO toSizeDTO(MenuItemSize s) {
    return new MenuItemSizeDetailDTO(
        s.getId(),
        s.getName(),
        s.getPrice(),
        s.getStockQuantity(),
        s.getInitialStock(),
        s.getLowStockAlertPercent(),
        s.getStockPercent(),
        s.isLowStock(),
        s.getAvailable(),
        s.getMaxFlavors() != null ? s.getMaxFlavors() : 1,
        s.getSlices()
    );
  }

  public MenuItemResponseDTO toDTO(MenuItem item) {
    List<MenuItemSizeDetailDTO> sizeDTOs = item.getSizes() != null
        ? item.getSizes().stream().map(this::toSizeDTO).toList()
        : List.of();

    List<ComplementGroupDetailDTO> groupDTOs = item.getComplementGroups() != null
        ? item.getComplementGroups().stream().map(g -> {
          List<ComplementItemDetailDTO> itemDTOs = g.getItems() != null
              ? g.getItems().stream().map(i -> new ComplementItemDetailDTO(
                  i.getId(), i.getName(), i.getPrice(), i.getAvailable()
              )).toList()
              : List.of();

          return new ComplementGroupDetailDTO(
              g.getId(),
              g.getName(),
              g.getRequired(),
              g.getMinQuantity(),
              g.getMaxQuantity(),
              itemDTOs,
              g.getGroupType() != null ? g.getGroupType() : ComplementGroupType.STANDARD
          );
        }).toList()
        : List.of();

    String imageUrl = storageService != null
        ? storageService.generatePresignedUrl(item.getImageKey())
        : null;

    return new MenuItemResponseDTO(
        item.getId(),
        item.getRestaurant().getId(),
        item.getName(),
        item.getDescription(),
        item.getBasePrice(),
        item.getAvailable(),
        sizeDTOs,
        groupDTOs,
        imageUrl,
        item.getCategory() != null ? item.getCategory() : MenuCategory.MAIN,
        item.getPizzaPricingRule() != null ? item.getPizzaPricingRule() : PizzaPricingRule.HIGHEST_PRICE,
        Boolean.TRUE.equals(item.getAlcoholic())
    );
  }
}

