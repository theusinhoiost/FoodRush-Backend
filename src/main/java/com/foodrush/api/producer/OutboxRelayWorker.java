package com.foodrush.api.producer;

import com.foodrush.api.enums.OrderStatus;
import com.foodrush.api.enums.OutboxStatus;
import com.foodrush.api.event.OrderStatusChangedEvent;
import com.foodrush.api.event.OutboxEventCreatedSignal;
import com.foodrush.api.model.OutboxEvent;
import com.foodrush.api.repository.OutboxEventRepository;
import com.foodrush.api.service.NotificationSseService;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

/**
 * Transactional Outbox Relay Worker.
 * Dispatches committed OutboxEvent rows to RabbitMQ using SELECT ... FOR UPDATE SKIP LOCKED
 * for multi-instance safety, exponential backoff retries, direct SSE fallback on broker outage,
 * and automatic pruning of old published rows.
 */
@Slf4j
@Component
public class OutboxRelayWorker {

  private static final long MAX_BACKOFF_SECONDS = 300L;

  private final OutboxEventRepository outboxEventRepository;
  private final RabbitTemplate rabbitTemplate;
  private final NotificationSseService notificationSseService;
  private final ObjectMapper objectMapper;
  private final boolean relayEnabled;
  private final int maxRetries;
  private final int retentionDays;

  public OutboxRelayWorker(
      OutboxEventRepository outboxEventRepository,
      RabbitTemplate rabbitTemplate,
      NotificationSseService notificationSseService,
      ObjectMapper objectMapper,
      @Value("${app.outbox.enabled:true}") boolean relayEnabled,
      @Value("${app.outbox.max-retries:5}") int maxRetries,
      @Value("${app.outbox.retention-days:7}") int retentionDays
  ) {
    this.outboxEventRepository = outboxEventRepository;
    this.rabbitTemplate = rabbitTemplate;
    this.notificationSseService = notificationSseService;
    this.objectMapper = objectMapper;
    this.relayEnabled = relayEnabled;
    this.maxRetries = Math.max(1, maxRetries);
    this.retentionDays = Math.max(1, retentionDays);
  }

  /**
   * Low-latency dispatch triggered immediately after the business transaction commits.
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onOutboxEventCommitted(OutboxEventCreatedSignal signal) {
    if (!relayEnabled) {
      return;
    }
    processPendingEvents();
  }

  /**
   * Safety-net poller for retries, restarts, or events committed while the broker was unavailable.
   */
  @Scheduled(fixedDelayString = "${app.outbox.poll-delay-ms:2000}")
  @Transactional
  public void pollAndRelay() {
    if (!relayEnabled) {
      return;
    }
    processPendingEvents();
  }

  @Transactional
  public int processPendingEvents() {
    List<OutboxEvent> pending = outboxEventRepository.findPendingBatchForUpdate(OffsetDateTime.now());
    if (pending.isEmpty()) {
      return 0;
    }

    int publishedCount = 0;
    for (OutboxEvent outbox : pending) {
      if (dispatchSingle(outbox)) {
        publishedCount++;
      }
    }
    return publishedCount;
  }

  private boolean dispatchSingle(OutboxEvent outbox) {
    OrderStatusChangedEvent event;
    try {
      event = objectMapper.readValue(outbox.getPayload(), OrderStatusChangedEvent.class);
    } catch (Exception deserializationEx) {
      log.error("Payload corrompido na outbox id={}; marcando como FAILED: {}",
          outbox.getId(), deserializationEx.getMessage());
      outbox.setStatus(OutboxStatus.FAILED);
      outbox.setLastError("Deserialization failed: " + deserializationEx.getMessage());
      outboxEventRepository.save(outbox);
      return false;
    }

    try {
      rabbitTemplate.convertAndSend(outbox.getExchangeName(), outbox.getRoutingKey(), event);
      outbox.setStatus(OutboxStatus.PUBLISHED);
      outbox.setPublishedAt(OffsetDateTime.now());
      outbox.setLastError(null);
      outboxEventRepository.save(outbox);
      log.debug("Outbox event {} publicado com sucesso [routingKey={}].", outbox.getId(), outbox.getRoutingKey());
      return true;
    } catch (AmqpException amqpEx) {
      int nextRetry = (outbox.getRetryCount() == null ? 0 : outbox.getRetryCount()) + 1;
      outbox.setRetryCount(nextRetry);
      outbox.setLastError(amqpEx.getMessage());

      // On first broker outage, deliver real-time SSE/WebPush immediately so users aren't delayed
      if (nextRetry == 1) {
        log.warn("RabbitMQ indisponível para outbox id={} ({}). Acionando fallback SSE e agendando retry.",
            outbox.getId(), outbox.getRoutingKey());
        dispatchDirectSseFallback(event);
      }

      if (nextRetry >= maxRetries) {
        outbox.setStatus(OutboxStatus.FAILED);
        log.error("Outbox event id={} atingiu limite de {} tentativas; marcado como FAILED.",
            outbox.getId(), maxRetries);
      } else {
        long backoffSeconds = Math.min(MAX_BACKOFF_SECONDS, 5L * (1L << Math.min(nextRetry - 1, 6)));
        outbox.setNextAttemptAt(OffsetDateTime.now().plusSeconds(backoffSeconds));
      }
      outboxEventRepository.save(outbox);
      return false;
    }
  }

  /**
   * Daily housekeeping: removes PUBLISHED outbox rows older than retentionDays.
   */
  @Scheduled(cron = "0 0 3 * * *")
  @Transactional
  public void cleanupOldPublishedEvents() {
    if (!relayEnabled) {
      return;
    }
    OffsetDateTime cutoff = OffsetDateTime.now().minusDays(retentionDays);
    int deleted = outboxEventRepository.deletePublishedOlderThan(OutboxStatus.PUBLISHED, cutoff);
    if (deleted > 0) {
      log.info("Limpeza da outbox concluída: {} eventos publicados removidos (> {} dias).", deleted, retentionDays);
    }
  }

  private void dispatchDirectSseFallback(OrderStatusChangedEvent event) {
    try {
      notificationSseService.notifyCustomer(event);
      if (event.newStatus() == OrderStatus.PAID || event.newStatus() == OrderStatus.CANCELED) {
        notificationSseService.notifyRestaurant(event);
      }
      if (event.newStatus() == OrderStatus.READY) {
        notificationSseService.notifyCouriers(event);
      }
    } catch (Exception fallbackEx) {
      log.warn("Falha no fallback direto de notificação SSE para o pedido {}: {}",
          event.orderId(), fallbackEx.getMessage());
    }
  }
}
