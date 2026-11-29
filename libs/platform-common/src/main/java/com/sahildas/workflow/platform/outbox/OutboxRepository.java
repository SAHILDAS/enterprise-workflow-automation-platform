package com.sahildas.workflow.platform.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Locks the oldest due events. SKIP LOCKED lets several relay instances run side by side
     * without publishing the same row twice.
     */
    @Query(value = """
            SELECT * FROM outbox_events
             WHERE source = :source AND published_at IS NULL AND next_attempt_at <= :now
             ORDER BY created_at
             LIMIT :limit
             FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockDueBatch(@Param("source") String source, @Param("now") Instant now,
                                   @Param("limit") int limit);

    @Query("select count(e) from OutboxEvent e where e.source = :source and e.publishedAt is null")
    long countPending(@Param("source") String source);

    @Modifying
    @Query("delete from OutboxEvent e where e.source = :source and e.publishedAt < :before")
    int deletePublishedBefore(@Param("source") String source, @Param("before") Instant before);
}
