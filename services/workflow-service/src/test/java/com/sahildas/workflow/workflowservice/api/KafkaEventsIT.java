package com.sahildas.workflow.workflowservice.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.contracts.events.ExecutionLifecycleEvent;
import com.sahildas.workflow.contracts.events.Topics;
import com.sahildas.workflow.workflowservice.support.IntegrationTest;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Outbox relay -> Kafka, and execution events -> run statistics (deduplicated, bad records to DLT). */
@IntegrationTest
// Its outbox relay and consumer keep running while the context is cached; close it so they
// cannot take events that belong to later test classes.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(KafkaEventsIT.KafkaInfrastructure.class)
@TestPropertySource(properties = {
        "platform.messaging.broker=kafka",
        "spring.kafka.listener.auto-startup=true",
        "platform.outbox.poll-interval-ms=200",
        "platform.outbox.initial-delay-ms=0"
})
class KafkaEventsIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaContainer broker;

    @Test
    void publishesLifecycleEventsAndAppliesRunStatistics() throws Exception {
        String body = mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kafka " + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID workflowId = UUID.fromString(json.readTree(body).get("id").asText());

        // 1. The outbox relay publishes WorkflowCreated with an eventType header.
        List<ConsumerRecord<String, String>> published = consume(Topics.WORKFLOW_LIFECYCLE, workflowId.toString());
        assertThat(published).isNotEmpty();
        ConsumerRecord<String, String> created = published.getFirst();
        assertThat(new String(created.headers().lastHeader(EventEnvelope.HEADER_EVENT_TYPE).value(), StandardCharsets.UTF_8))
                .isEqualTo(EventTypes.WORKFLOW_CREATED);
        assertThat(json.readTree(created.value()).at("/payload/workflowId").asText()).isEqualTo(workflowId.toString());

        // 2. Execution events update stats; a redelivered event is counted once.
        String started = envelope(EventTypes.EXECUTION_STARTED, workflowId, "RUNNING");
        kafka.send(Topics.EXECUTION_LIFECYCLE, workflowId.toString(), started).get();
        kafka.send(Topics.EXECUTION_LIFECYCLE, workflowId.toString(), started).get();
        kafka.send(Topics.EXECUTION_LIFECYCLE, workflowId.toString(),
                envelope(EventTypes.EXECUTION_FAILED, workflowId, "FAILED")).get();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            JsonNode workflow = json.readTree(mvc.perform(get("/api/v1/workflows/{id}", workflowId))
                    .andReturn().getResponse().getContentAsString());
            assertThat(workflow.at("/stats/runCount").asLong()).isEqualTo(1);
            assertThat(workflow.at("/stats/failureCount").asLong()).isEqualTo(1);
            assertThat(workflow.at("/stats/lastRunStatus").asText()).isEqualTo("FAILED");
        });

        // 3. A malformed record is parked on the dead-letter topic instead of blocking the partition.
        kafka.send(Topics.EXECUTION_LIFECYCLE, "poison", "{not json").get();
        assertThat(consume(Topics.EXECUTION_LIFECYCLE + ".DLT", "poison")).isNotEmpty();
    }

    private String envelope(String type, UUID workflowId, String status) throws Exception {
        return json.writeValueAsString(new EventEnvelope(UUID.randomUUID(), type, 1, "WorkflowExecution",
                UUID.randomUUID().toString(), Instant.now(),
                json.valueToTree(new ExecutionLifecycleEvent(UUID.randomUUID(), workflowId, 1, status, null, null))));
    }

    private List<ConsumerRecord<String, String>> consume(String topic, String key) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<ConsumerRecord<String, String>> matching = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            await().atMost(Duration.ofSeconds(30)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(r -> {
                    if (key.equals(r.key())) {
                        matching.add(r);
                    }
                });
                return !matching.isEmpty();
            });
        }
        return matching;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class KafkaInfrastructure {
        @Bean
        @ServiceConnection
        KafkaContainer kafkaContainer() {
            return new KafkaContainer("apache/kafka:3.8.0");
        }
    }
}
