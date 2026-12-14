package com.foodrush.api.producer;

import com.foodrush.api.config.RabbitMQConfig;
import com.foodrush.api.enums.OutboxStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.event.OutboxEventCreatedSignal;
import com.foodrush.api.model.OutboxEvent;
import com.foodrush.api.repository.OutboxEventRepository;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Persists OrderStatusChangedEvent into the transactional outbox table within the caller's
 * PostgreSQL transaction, guaranteeing atomic consistency between database state and RabbitMQ
 * messaging (eliminating the Dual Write Problem).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventProducer {

  private static final String AGGREGATE_TYPE_ORDER = "ORDER";
  private static final String EVENT_TYPE_STATUS_CHANGED = "OrderStatusChangedEvent";

  private final OutboxEventRepository outboxEventRepository;
  private final ObjectMapper objectMapper;
  private final ApplicationEventPublisher applicationEventPublisher;

  @Transactional
  public void publishStatusChanged(OrderStatusChangedEvent event) {
    String routingKey = "order." + event.newStatus().name().toLowerCase();
    String payloadJson = objectMapper.writeValueAsString(event);

    OutboxEvent outboxEvent = new OutboxEvent();
    outboxEvent.setAggregateType(AGGREGATE_TYPE_ORDER);
    outboxEvent.setAggregateId(event.orderId());
    outboxEvent.setEventType(EVENT_TYPE_STATUS_CHANGED);
    outboxEvent.setExchangeName(RabbitMQConfig.ORDERS_EXCHANGE);
    outboxEvent.setRoutingKey(routingKey);
    outboxEvent.setPayload(payloadJson);
    outboxEvent.setStatus(OutboxStatus.PENDING);
    outboxEvent.setRetryCount(0);
    outboxEvent.setNextAttemptAt(OffsetDateTime.now());

    OutboxEvent saved = outboxEventRepository.save(outboxEvent);
    log.info("Evento gravado na Outbox transacional [id={}, routingKey={}, orderId={}]",
        saved.getId(), routingKey, event.orderId());

    // Signals OutboxRelayWorker to dispatch immediately once the outer DB transaction commits
    applicationEventPublisher.publishEvent(new OutboxEventCreatedSignal(saved.getId()));
  }
}
