package com.sahildas.workflow.platform.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class OutboxConfiguration {

    @Bean
    OutboxWriter outboxWriter(OutboxRepository repository, ObjectMapper objectMapper, Clock clock,
                              @Value("${spring.application.name}") String source) {
        return new OutboxWriter(repository, objectMapper, clock, source);
    }

    @Bean
    OutboxMaintenance outboxMaintenance(OutboxRepository repository, OutboxProperties properties, Clock clock,
                                        @Value("${spring.application.name}") String source,
                                        MeterRegistry meterRegistry) {
        Gauge.builder("platform.outbox.pending", repository, r -> r.countPending(source))
                .description("Events written but not yet published")
                .register(meterRegistry);
        return new OutboxMaintenance(repository, properties, clock, source);
    }

    /** Without Kafka (e.g. the free-tier AWS stack) events simply accumulate until it is enabled. */
    @Bean
    @ConditionalOnProperty(prefix = "platform.kafka", name = "enabled", havingValue = "true")
    OutboxRelay outboxRelay(OutboxRepository repository, KafkaTemplate<String, String> kafkaTemplate,
                            TransactionTemplate transactionTemplate, OutboxProperties properties, Clock clock,
                            @Value("${spring.application.name}") String source, MeterRegistry meterRegistry) {
        return new OutboxRelay(repository, kafkaTemplate, transactionTemplate, properties, clock, source,
                meterRegistry);
    }
}
