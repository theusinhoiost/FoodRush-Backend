package com.foodrush.api.event;

import java.util.UUID;

/**
 * Lightweight in-JVM Spring application event emitted when an OutboxEvent is persisted,
 * allowing OutboxRelayWorker to dispatch immediately on TransactionPhase.AFTER_COMMIT.
 */
public record OutboxEventCreatedSignal(UUID outboxEventId) {}
