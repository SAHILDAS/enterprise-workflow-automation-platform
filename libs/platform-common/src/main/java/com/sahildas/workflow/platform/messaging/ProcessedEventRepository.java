package com.sahildas.workflow.platform.messaging;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, ProcessedEvent.Key> {

    /** @return 1 the first time this (event, consumer) pair is seen, 0 on a redelivery */
    @Modifying
    @Query(value = """
            INSERT INTO processed_events (event_id, consumer, processed_at)
            VALUES (:eventId, :consumer, :now)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int markProcessed(@Param("eventId") UUID eventId, @Param("consumer") String consumer, @Param("now") Instant now);
}
