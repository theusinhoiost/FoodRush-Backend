package com.foodrush.api.producer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodrush.api.config.RabbitMQConfig;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.OutboxStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.model.OutboxEvent;
import com.foodrush.api.repository.OutboxEventRepository;
import com.foodrush.api.service.NotificationSseService;
import java.net.ConnectException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class OutboxRelayWorkerTest {

  @Mock
  private OutboxEventRepository outboxEventRepository;

  @Mock
  private RabbitTemplate rabbitTemplate;

  @Mock
  private NotificationSseService notificationSseService;

  private ObjectMapper objectMapper;
  private OutboxRelayWorker relayWorker;

  @BeforeEach
  void setUp() {
    objectMapper = new ObjectMapper();
    relayWorker = new OutboxRelayWorker(
        outboxEventRepository,
        rabbitTemplate,
        notificationSseService,
        objectMapper,
        true,
        3,
        7
    );
  }

  @Test
  @DisplayName("Should publish pending outbox event to RabbitMQ and mark it PUBLISHED")
  void shouldPublishPendingEventAndMarkAsPublished() {
    OrderStatusChangedEvent payload = new OrderStatusChangedEvent(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        OrderStatus.CREATED,
        OrderStatus.PAID,
        OffsetDateTime.now(ZoneOffset.UTC)
    );
    OutboxEvent outbox = buildPendingOutbox("order.paid", payload);

    when(outboxEventRepository.findPendingBatchForUpdate(any(OffsetDateTime.class)))
        .thenReturn(List.of(outbox));

    int count = relayWorker.processPendingEvents();

    assertThat(count).isEqualTo(1);
    assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    assertThat(outbox.getPublishedAt()).isNotNull();
    assertThat(outbox.getLastError()).isNull();
    verify(rabbitTemplate, times(1))
        .convertAndSend(RabbitMQConfig.ORDERS_EXCHANGE, "order.paid", payload);
    verify(notificationSseService, never()).notifyCustomer(any());
  }

  @Test
  @DisplayName("Should trigger SSE fallback on first RabbitMQ outage, schedule retry with backoff, and mark FAILED at maxRetries")
  void shouldFallbackToSseAndRetryWithExponentialBackoff() {
    OrderStatusChangedEvent payload = new OrderStatusChangedEvent(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        OrderStatus.PAID,
        OrderStatus.CANCELED,
        OffsetDateTime.now(ZoneOffset.UTC)
    );
    OutboxEvent outbox = buildPendingOutbox("order.canceled", payload);

    when(outboxEventRepository.findPendingBatchForUpdate(any(OffsetDateTime.class)))
        .thenReturn(List.of(outbox));
    doThrow(new AmqpConnectException(new ConnectException("Connection refused")))
        .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

    // Attempt 1 -> stays PENDING with backoff + triggers SSE fallback once
    assertThat(relayWorker.processPendingEvents()).isZero();
    assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
    assertThat(outbox.getRetryCount()).isEqualTo(1);
    assertThat(outbox.getNextAttemptAt()).isAfter(OffsetDateTime.now().minusSeconds(1));
    verify(notificationSseService, times(1)).notifyCustomer(payload);
    verify(notificationSseService, times(1)).notifyRestaurant(payload);

    // Attempt 2 -> stays PENDING, does NOT spam SSE fallback again
    relayWorker.processPendingEvents();
    assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
    assertThat(outbox.getRetryCount()).isEqualTo(2);
    verify(notificationSseService, times(1)).notifyCustomer(payload);

    // Attempt 3 (= maxRetries) -> marked FAILED
    relayWorker.processPendingEvents();
    assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.FAILED);
    assertThat(outbox.getRetryCount()).isEqualTo(3);
  }

  @Test
  @DisplayName("Should prune published events older than retention window")
  void shouldCleanupOldPublishedEvents() {
    when(outboxEventRepository.deletePublishedOlderThan(eq(OutboxStatus.PUBLISHED), any(OffsetDateTime.class)))
        .thenReturn(12);

    relayWorker.cleanupOldPublishedEvents();

    verify(outboxEventRepository, times(1))
        .deletePublishedOlderThan(eq(OutboxStatus.PUBLISHED), any(OffsetDateTime.class));
  }

  private OutboxEvent buildPendingOutbox(String routingKey, OrderStatusChangedEvent payload) {
    OutboxEvent event = new OutboxEvent();
    event.setId(UUID.randomUUID());
    event.setAggregateType("ORDER");
    event.setAggregateId(payload.orderId());
    event.setEventType("OrderStatusChangedEvent");
    event.setExchangeName(RabbitMQConfig.ORDERS_EXCHANGE);
    event.setRoutingKey(routingKey);
    event.setPayload(objectMapper.writeValueAsString(payload));
    event.setStatus(OutboxStatus.PENDING);
    event.setRetryCount(0);
    event.setNextAttemptAt(OffsetDateTime.now().minusSeconds(1));
    return event;
  }
}
