package com.foodrush.api.service;

import com.foodrush.api.dto.request.AddressRequestDTO;
import com.foodrush.api.dto.request.UserAddressRequestDTO;
import com.foodrush.api.dto.response.UserAddressResponseDTO;
import com.foodrush.api.exception.BusinessException;
import com.foodrush.api.model.Address;
import com.foodrush.api.model.User;
import com.foodrush.api.model.UserAddress;
import com.foodrush.api.repository.UserAddressRepository;
import com.foodrush.api.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserAddressService {

  private final UserRepository userRepository;
  private final UserAddressRepository userAddressRepository;
  private final GeocodingService geocodingService;

  @Transactional
  public List<UserAddressResponseDTO> listMyAddresses(String authenticatedEmail) {
    User user = resolveUser(authenticatedEmail);
    List<UserAddress> existing =
        userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());

    if (existing.isEmpty() && user.getAddress() != null) {
      Address primary = user.getAddress();
      UserAddress migrated = UserAddress.builder()
          .user(user)
          .label("Principal")
          .cep(primary.getCep())
          .street(primary.getStreet())
          .number(primary.getNumber())
          .complement(primary.getComplement())
          .neighborhood(primary.getNeighborhood())
          .city(primary.getCity())
          .state(primary.getState())
          .latitude(primary.getLatitude())
          .longitude(primary.getLongitude())
          .isDefault(true)
          .build();
      existing = List.of(userAddressRepository.save(migrated));
    }

    return existing.stream().map(this::toDTO).toList();
  }

  @Transactional
  public UserAddressResponseDTO addMyAddress(String authenticatedEmail, UserAddressRequestDTO dto) {
    User user = resolveUser(authenticatedEmail);
    Address resolved = geocodingService.resolveAddress(
        new AddressRequestDTO(
            dto.cep(),
            dto.number(),
            dto.complement(),
            dto.street(),
            dto.neighborhood(),
            dto.city(),
            dto.state()
        )
    );

    List<UserAddress> currentList =
        userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());
    boolean shouldBeDefault = Boolean.TRUE.equals(dto.isDefault()) || currentList.isEmpty();

    if (shouldBeDefault) {
      for (UserAddress item : currentList) {
        if (Boolean.TRUE.equals(item.getIsDefault())) {
          item.setIsDefault(false);
        }
      }
      if (!currentList.isEmpty()) {
        userAddressRepository.saveAll(currentList);
      }
    }

    String label = (dto.label() != null && !dto.label().isBlank()) ? dto.label().trim() : "Casa";
    UserAddress saved = userAddressRepository.save(
        UserAddress.builder()
            .user(user)
            .label(label)
            .cep(resolved.getCep())
            .street(resolved.getStreet())
            .number(resolved.getNumber())
            .complement(resolved.getComplement())
            .neighborhood(resolved.getNeighborhood())
            .city(resolved.getCity())
            .state(resolved.getState())
            .latitude(dto.latitude() != null ? dto.latitude() : resolved.getLatitude())
            .longitude(dto.longitude() != null ? dto.longitude() : resolved.getLongitude())
            .isDefault(shouldBeDefault)
            .build()
    );

    if (shouldBeDefault) {
      syncPrimaryUserAddress(user, saved);
    }

    return toDTO(saved);
  }

  @Transactional
  public UserAddressResponseDTO setDefaultAddress(String authenticatedEmail, UUID addressId) {
    User user = resolveUser(authenticatedEmail);
    UserAddress target = userAddressRepository
        .findByIdAndUserId(addressId, user.getId())
        .orElseThrow(() -> new BusinessException("Endereço não encontrado para este usuário."));

    List<UserAddress> all =
        userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());
    for (UserAddress item : all) {
      item.setIsDefault(item.getId().equals(target.getId()));
    }
    userAddressRepository.saveAll(all);
    syncPrimaryUserAddress(user, target);

    return toDTO(target);
  }

  @Transactional
  public void deleteMyAddress(String authenticatedEmail, UUID addressId) {
    User user = resolveUser(authenticatedEmail);
    UserAddress target = userAddressRepository
        .findByIdAndUserId(addressId, user.getId())
        .orElseThrow(() -> new BusinessException("Endereço não encontrado para este usuário."));

    boolean wasDefault = Boolean.TRUE.equals(target.getIsDefault());
    userAddressRepository.delete(target);

    if (wasDefault) {
      List<UserAddress> remaining =
          userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId());
      if (!remaining.isEmpty()) {
        UserAddress nextDefault = remaining.getFirst();
        nextDefault.setIsDefault(true);
        userAddressRepository.save(nextDefault);
        syncPrimaryUserAddress(user, nextDefault);
      }
    }
  }

  private void syncPrimaryUserAddress(User user, UserAddress source) {
    Address primary = user.getAddress();
    if (primary == null) {
      primary = new Address();
      user.setAddress(primary);
    }
    primary.setCep(source.getCep());
    primary.setStreet(source.getStreet());
    primary.setNumber(source.getNumber());
    primary.setComplement(source.getComplement());
    primary.setNeighborhood(source.getNeighborhood());
    primary.setCity(source.getCity());
    primary.setState(source.getState());
    primary.setLatitude(source.getLatitude());
    primary.setLongitude(source.getLongitude());
    userRepository.save(user);
  }

  private User resolveUser(String email) {
    if (email == null || email.isBlank()) {
      throw new BusinessException("Usuário não autenticado.");
    }
    return userRepository
        .findByEmail(email)
        .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
  }

  private UserAddressResponseDTO toDTO(UserAddress addr) {
    return new UserAddressResponseDTO(
        addr.getId(),
        addr.getLabel(),
        addr.getCep(),
        addr.getStreet(),
        addr.getNumber(),
        addr.getComplement(),
        addr.getNeighborhood(),
        addr.getCity(),
        addr.getState(),
        addr.getLatitude(),
        addr.getLongitude(),
        Boolean.TRUE.equals(addr.getIsDefault())
    );
  }
}
