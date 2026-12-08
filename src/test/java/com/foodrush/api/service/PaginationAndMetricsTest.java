package com.foodrush.api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodrush.api.dto.response.AdminMetricsResponseDTO;
import com.foodrush.api.dto.response.AdminRestaurantResponseDTO;
import com.foodrush.api.dto.response.AdminUserResponseDTO;
import com.foodrush.api.dto.response.PageResponseDTO;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.OrderRepository;
import com.foodrush.api.repository.RestaurantRepository;
import com.foodrush.api.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class PaginationAndMetricsTest {

  @Mock private RestaurantRepository restaurantRepository;
  @Mock private UserRepository userRepository;
  @Mock private OrderRepository orderRepository;

  private AdminService adminService;

  @BeforeEach
  void setUp() {
    adminService = new AdminService(restaurantRepository, userRepository, orderRepository);
  }

  @Test
  void getRestaurantsPaged_returnsStablePageResponseAndCapsSizeAt100() {
    User owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setName("Carlos");
    owner.setEmail("carlos@foodrush.com");

    Restaurant r = Restaurant.builder()
        .id(UUID.randomUUID())
        .owner(owner)
        .tradeName("Burger Rush")
        .cnpj("48555407000133")
        .phone("11988881111")
        .baseDeliveryFee(new BigDecimal("6.90"))
        .commissionRate(new BigDecimal("10.00"))
        .isOpen(true)
        .build();

    when(restaurantRepository.findAll(any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(r), PageRequest.of(0, 100), 1));

    PageResponseDTO<AdminRestaurantResponseDTO> page = adminService.getRestaurantsPaged(-1, 500);

    assertEquals(0, page.page());
    assertEquals(100, page.size());
    assertEquals(1, page.totalElements());
    assertEquals(1, page.totalPages());
    assertTrue(page.first());
    assertTrue(page.last());
    assertEquals("Burger Rush", page.content().getFirst().tradeName());
  }

  @Test
  void getUsersPaged_filtersByRoleWhenProvided() {
    User u = new User();
    u.setId(UUID.randomUUID());
    u.setName("Matheus");
    u.setEmail("cliente@foodrush.com");
    u.setRole(RoleType.CLIENT);
    u.setActive(true);

    when(userRepository.findAllByRole(eq(RoleType.CLIENT), any(Pageable.class)))
        .thenReturn(new PageImpl<>(List.of(u), PageRequest.of(0, 20), 1));

    PageResponseDTO<AdminUserResponseDTO> page = adminService.getUsersPaged(0, 20, RoleType.CLIENT);

    assertEquals(1, page.content().size());
    assertEquals(RoleType.CLIENT, page.content().getFirst().role());
    verify(userRepository).findAllByRole(eq(RoleType.CLIENT), any(Pageable.class));
  }

  @Test
  void getMetrics_usesSqlAggregationWithoutLoadingAllOrders() {
    when(restaurantRepository.count()).thenReturn(25L);
    when(restaurantRepository.countByMpConnectedTrue()).thenReturn(20L);
    when(userRepository.count()).thenReturn(1500L);
    when(orderRepository.count()).thenReturn(10000L);
    when(orderRepository.sumGrossVolume()).thenReturn(new BigDecimal("450000.00"));
    when(orderRepository.sumPlatformCommissionFees()).thenReturn(new BigDecimal("42500.50"));

    AdminMetricsResponseDTO metrics = adminService.getMetrics();

    assertEquals(new BigDecimal("450000.00"), metrics.totalGrossVolume());
    assertEquals(new BigDecimal("42500.50"), metrics.totalPlatformFees());
    verify(orderRepository, never()).findAll();
  }
}
