package com.sahildas.workflow.platform.outbox;

import com.sahildas.workflow.contracts.events.EventEnvelope;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Publishes outbox rows to Kafka, oldest first. Each send waits for the broker acknowledgement
 * before the row is marked published, giving at-least-once delivery; consumers dedupe on eventId.
 * On the first failure the batch stops so events for one aggregate stay in order.
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final OutboxProperties properties;
    private final Clock clock;
    private final String source;
    private final Counter published;
    private final Counter failures;

    public OutboxRelay(OutboxRepository repository, KafkaTemplate<String, String> kafkaTemplate,
                       TransactionTemplate transactionTemplate, OutboxProperties properties, Clock clock,
                       String source, MeterRegistry meterRegistry) {
        this.repository = repository;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = transactionTemplate;
        this.properties = properties;
        this.clock = clock;
        this.source = source;
        this.published = Counter.builder("platform.outbox.published").register(meterRegistry);
        this.failures = Counter.builder("platform.outbox.failures").register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${platform.outbox.poll-interval-ms:1000}",
            initialDelayString = "${platform.outbox.initial-delay-ms:5000}")
    public void relay() {
        Integer sent;
        do {
            sent = transactionTemplate.execute(status -> publishBatch());
        } while (sent != null && sent == properties.getBatchSize());
    }

    int publishBatch() {
        List<OutboxEvent> batch = repository.lockDueBatch(source, clock.instant(), properties.getBatchSize());
        int sent = 0;
        for (OutboxEvent event : batch) {
            try {
                send(event);
                event.markPublished(clock.instant());
                published.increment();
                sent++;
            } catch (Exception ex) {
                Instant retryAt = clock.instant().plus(backoff(event.getAttempts() + 1));
                event.markFailed(rootMessage(ex), retryAt);
                failures.increment();
                log.warn("Outbox publish failed for event {} ({}), attempt {}, retrying at {}: {}",
                        event.getId(), event.getEventType(), event.getAttempts(), retryAt, rootMessage(ex));
                return -1;
            }
        }
        return sent;
    }

    private void send(OutboxEvent event) throws Exception {
        ProducerRecord<String, String> record = new ProducerRecord<>(
                event.getTopic(), event.getAggregateId(), event.getEnvelope().toString());
        record.headers().add(EventEnvelope.HEADER_EVENT_TYPE, event.getEventType().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EventEnvelope.HEADER_EVENT_ID, event.getId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EventEnvelope.HEADER_SCHEMA_VERSION,
                String.valueOf(OutboxWriter.SCHEMA_VERSION).getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get(properties.getSendTimeout().toMillis(), TimeUnit.MILLISECONDS);
    }

    Duration backoff(int attempt) {
        long seconds = (long) Math.min(Math.pow(2, Math.min(attempt, 20)), properties.getMaxBackoff().toSeconds());
        return Duration.ofSeconds(Math.max(1, seconds));
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
