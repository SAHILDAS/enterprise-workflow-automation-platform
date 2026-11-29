package com.sahildas.workflow.platform.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

    /** With broker {@code none} there is no relay: events accumulate until a broker is configured. */
    @Bean
    @ConditionalOnExpression("!'${platform.messaging.broker:kafka}'.equalsIgnoreCase('none')")
    OutboxRelay outboxRelay(OutboxRepository repository, EventPublisher publisher,
                            TransactionTemplate transactionTemplate, OutboxProperties properties, Clock clock,
                            @Value("${spring.application.name}") String source, MeterRegistry meterRegistry) {
        return new OutboxRelay(repository, publisher, transactionTemplate, properties, clock, source,
                meterRegistry);
    }
}
