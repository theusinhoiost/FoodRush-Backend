package com.foodrush.api.repository;

import com.foodrush.api.enums.OutboxStatus;
import com.foodrush.api.model.OutboxEvent;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

  @Query(
      value = """
          SELECT * FROM outbox_events
          WHERE status = 'PENDING'
            AND next_attempt_at <= :now
          ORDER BY created_at ASC
          LIMIT 50
          FOR UPDATE SKIP LOCKED
          """,
      nativeQuery = true
  )
  List<OutboxEvent> findPendingBatchForUpdate(@Param("now") OffsetDateTime now);

  List<OutboxEvent> findByAggregateIdOrderByCreatedAtAsc(UUID aggregateId);

  @Modifying
  @Query("DELETE FROM OutboxEvent e WHERE e.status = :status AND e.publishedAt < :cutoff")
  int deletePublishedOlderThan(
      @Param("status") OutboxStatus status,
      @Param("cutoff") OffsetDateTime cutoff
  );
}
