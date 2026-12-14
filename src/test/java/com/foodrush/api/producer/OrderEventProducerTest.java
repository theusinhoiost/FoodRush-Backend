package com.foodrush.api.producer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodrush.api.config.RabbitMQConfig;
import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.OutboxStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.event.OutboxEventCreatedSignal;
import com.foodrush.api.model.OutboxEvent;
import com.foodrush.api.repository.OutboxEventRepository;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class OrderEventProducerTest {

  @Mock
  private OutboxEventRepository outboxEventRepository;

  @Mock
  private ApplicationEventPublisher applicationEventPublisher;

  private OrderEventProducer orderEventProducer;

  @BeforeEach
  void setUp() {
    orderEventProducer = new OrderEventProducer(
        outboxEventRepository,
        new ObjectMapper(),
        applicationEventPublisher
    );
  }

  @Test
  @DisplayName("Deve gravar evento na Outbox transacional com routing key correta e emitir sinal AFTER_COMMIT")
  void shouldPersistOutboxEventAtomicallyAndPublishSignal() {
    UUID orderId = UUID.randomUUID();
    UUID customerId = UUID.randomUUID();
    UUID restaurantId = UUID.randomUUID();
    UUID savedId = UUID.randomUUID();

    when(outboxEventRepository.save(any(OutboxEvent.class))).thenAnswer(inv -> {
      OutboxEvent e = inv.getArgument(0);
      e.setId(savedId);
      return e;
    });

    OrderStatusChangedEvent event = new OrderStatusChangedEvent(
        orderId,
        customerId,
        restaurantId,
        OrderStatus.CREATED,
        OrderStatus.PAID,
        OffsetDateTime.now()
    );

    orderEventProducer.publishStatusChanged(event);

    ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
    verify(outboxEventRepository, times(1)).save(captor.capture());

    OutboxEvent persisted = captor.getValue();
    assertThat(persisted.getAggregateType()).isEqualTo("ORDER");
    assertThat(persisted.getAggregateId()).isEqualTo(orderId);
    assertThat(persisted.getExchangeName()).isEqualTo(RabbitMQConfig.ORDERS_EXCHANGE);
    assertThat(persisted.getRoutingKey()).isEqualTo("order.paid");
    assertThat(persisted.getStatus()).isEqualTo(OutboxStatus.PENDING);
    assertThat(persisted.getRetryCount()).isZero();
    assertThat(persisted.getPayload()).contains(orderId.toString());

    verify(applicationEventPublisher, times(1)).publishEvent(new OutboxEventCreatedSignal(savedId));
  }
}
