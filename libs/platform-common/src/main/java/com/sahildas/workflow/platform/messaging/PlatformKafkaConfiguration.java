package com.sahildas.workflow.platform.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.sahildas.workflow.platform.outbox.EventPublisher;
import com.sahildas.workflow.platform.outbox.KafkaEventPublisher;
import com.sahildas.workflow.platform.outbox.OutboxProperties;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class PlatformKafkaConfiguration {

    /** Dead-letter topic name is {@code <topic>.DLT}. */
    public static final String DLT_SUFFIX = ".DLT";

    @Bean
    IdempotencyGuard idempotencyGuard(ProcessedEventRepository repository, Clock clock) {
        return new IdempotencyGuard(repository, clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "platform.messaging", name = "broker", havingValue = "kafka", matchIfMissing = true)
    EventPublisher kafkaEventPublisher(KafkaTemplate<String, String> kafkaTemplate, OutboxProperties properties) {
        return new KafkaEventPublisher(kafkaTemplate, properties.getSendTimeout());
    }

    /**
     * Retries a failing record a few times with backoff, then parks it on {@code <topic>.DLT}
     * so one bad message can never block a partition. Malformed payloads skip the retries.
     */
    @Bean
    @ConditionalOnProperty(prefix = "platform.messaging", name = "broker", havingValue = "kafka", matchIfMissing = true)
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        ExponentialBackOff backOff = new ExponentialBackOff(1_000L, 2.0);
        backOff.setMaxElapsedTime(15_000L);
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, ex) -> new TopicPartition(record.topic() + DLT_SUFFIX, -1));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(JsonProcessingException.class, IllegalArgumentException.class);
        return handler;
    }
}
