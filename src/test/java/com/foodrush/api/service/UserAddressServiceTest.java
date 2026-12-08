package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.request.UserAddressRequestDTO;
import com.foodrush.api.dto.response.UserAddressResponseDTO;
import com.foodrush.api.model.Address;
import com.foodrush.api.model.User;
import com.foodrush.api.model.UserAddress;
import com.foodrush.api.repository.UserAddressRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserAddressServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private UserAddressRepository userAddressRepository;
  @Mock private GeocodingService geocodingService;

  private UserAddressService service;
  private User user;

  @BeforeEach
  void setUp() {
    service = new UserAddressService(userRepository, userAddressRepository, geocodingService);
    user = new User();
    user.setId(UUID.randomUUID());
    user.setEmail("cliente@foodrush.com");
  }

  @Test
  void addMyAddress_firstAddressBecomesDefaultAndSyncsPrimaryUserAddress() {
    Address resolved = new Address();
    resolved.setCep("01310100");
    resolved.setStreet("Av. Paulista");
    resolved.setNumber("1000");
    resolved.setNeighborhood("Bela Vista");
    resolved.setCity("São Paulo");
    resolved.setState("SP");
    resolved.setLatitude(new BigDecimal("-23.564886"));
    resolved.setLongitude(new BigDecimal("-46.651918"));

    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(geocodingService.resolveAddress(any())).thenReturn(resolved);
    when(userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId()))
        .thenReturn(List.of());
    when(userAddressRepository.save(any(UserAddress.class))).thenAnswer(inv -> {
      UserAddress ua = inv.getArgument(0);
      ua.setId(UUID.randomUUID());
      return ua;
    });

    UserAddressResponseDTO res = service.addMyAddress(
        "cliente@foodrush.com",
        new UserAddressRequestDTO("Casa", "01310100", null, "1000", null, null, null, null, null, null, false)
    );

    assertTrue(res.isDefault());
    assertEquals("Casa", res.label());
    assertEquals("Av. Paulista", user.getAddress().getStreet());
    verify(userRepository).save(user);
  }

  @Test
  void setDefaultAddress_switchesDefaultAndSyncsPrimaryUserAddress() {
    UserAddress first = UserAddress.builder()
        .id(UUID.randomUUID())
        .user(user)
        .label("Casa")
        .street("Rua A")
        .number("10")
        .neighborhood("Centro")
        .city("São Paulo")
        .state("SP")
        .isDefault(true)
        .build();

    UserAddress second = UserAddress.builder()
        .id(UUID.randomUUID())
        .user(user)
        .label("Trabalho")
        .street("Rua B")
        .number("200")
        .neighborhood("Jardins")
        .city("São Paulo")
        .state("SP")
        .isDefault(false)
        .build();

    when(userRepository.findByEmail("cliente@foodrush.com")).thenReturn(Optional.of(user));
    when(userAddressRepository.findByIdAndUserId(second.getId(), user.getId())).thenReturn(Optional.of(second));
    when(userAddressRepository.findAllByUserIdOrderByIsDefaultDescCreatedAtDesc(user.getId()))
        .thenReturn(List.of(first, second));

    UserAddressResponseDTO res = service.setDefaultAddress("cliente@foodrush.com", second.getId());

    assertTrue(res.isDefault());
    assertFalse(first.getIsDefault());
    assertTrue(second.getIsDefault());
    assertEquals("Rua B", user.getAddress().getStreet());
    verify(userAddressRepository).saveAll(any());
  }
}
