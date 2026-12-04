package com.foodrush.api.consumer;

import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.service.NotificationSseService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.verify;

class OrderConsumersTest {

    private final NotificationSseService notificationSseService = Mockito.mock(NotificationSseService.class);
    private final RestaurantOrderConsumer restaurantConsumer = new RestaurantOrderConsumer(notificationSseService);
    private final CourierDispatchConsumer courierConsumer = new CourierDispatchConsumer(notificationSseService);
    private final CustomerTimelineConsumer customerConsumer = new CustomerTimelineConsumer(notificationSseService);

    @Test
    @DisplayName("Deve consumir evento na fila do restaurante e encaminhar notificação SSE")
    void shouldConsumeRestaurantOrder() {
        OrderStatusChangedEvent event = new OrderStatusChangedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                OrderStatus.CREATED,
                OrderStatus.PAID,
                OffsetDateTime.now()
        );

        assertDoesNotThrow(() -> restaurantConsumer.consumeRestaurantOrder(event));
        verify(notificationSseService).notifyRestaurant(event);
    }

    @Test
    @DisplayName("Deve consumir evento na fila de despacho de entregadores e encaminhar notificação SSE")
    void shouldConsumeCourierDispatch() {
        OrderStatusChangedEvent event = new OrderStatusChangedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                OrderStatus.PREPARING,
                OrderStatus.READY,
                OffsetDateTime.now()
        );

        assertDoesNotThrow(() -> courierConsumer.consumeCourierDispatch(event));
        verify(notificationSseService).notifyCouriers(event);
    }

    @Test
    @DisplayName("Deve consumir evento na fila de timeline do cliente e encaminhar notificação SSE")
    void shouldConsumeCustomerTimeline() {
        OrderStatusChangedEvent event = new OrderStatusChangedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                OrderStatus.READY,
                OrderStatus.IN_ROUTE,
                OffsetDateTime.now()
        );

        assertDoesNotThrow(() -> customerConsumer.consumeCustomerTimeline(event));
        verify(notificationSseService).notifyCustomer(event);
    }
}

