package com.foodrush.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.RoleType;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.model.Restaurant;
import com.foodrush.api.model.User;
import com.foodrush.api.repository.RestaurantRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@ExtendWith(MockitoExtension.class)
class NotificationSseServiceTest {

  @Mock
  private RestaurantRepository restaurantRepository;

  @InjectMocks
  private NotificationSseService notificationSseService;

  @Test
  void shouldSubscribeAndDispatchCustomerNotificationWithoutErrors() {
    UUID customerId = UUID.randomUUID();
    SseEmitter emitter = notificationSseService.subscribe(customerId, RoleType.CLIENT);
    assertThat(emitter).isNotNull();

    OrderStatusChangedEvent event = new OrderStatusChangedEvent(
        UUID.randomUUID(),
        customerId,
        UUID.randomUUID(),
        OrderStatus.PAID,
        OrderStatus.PREPARING,
        OffsetDateTime.now()
    );

    notificationSseService.notifyCustomer(event);
  }

  @Test
  void shouldDispatchRestaurantNotificationToOwnerAndAdmins() {
    UUID ownerId = UUID.randomUUID();
    UUID adminId = UUID.randomUUID();
    UUID restaurantId = UUID.randomUUID();

    User owner = new User();
    owner.setId(ownerId);
    Restaurant restaurant = new Restaurant();
    restaurant.setId(restaurantId);
    restaurant.setTradeName("Burger Rush");
    restaurant.setOwner(owner);

    when(restaurantRepository.findById(restaurantId)).thenReturn(Optional.of(restaurant));

    assertThat(notificationSseService.subscribe(ownerId, RoleType.RESTAURANT)).isNotNull();
    assertThat(notificationSseService.subscribe(adminId, RoleType.ADMIN)).isNotNull();

    OrderStatusChangedEvent event = new OrderStatusChangedEvent(
        UUID.randomUUID(),
        UUID.randomUUID(),
        restaurantId,
        OrderStatus.CREATED,
        OrderStatus.PAID,
        OffsetDateTime.now()
    );

    notificationSseService.notifyRestaurant(event);
  }
}
