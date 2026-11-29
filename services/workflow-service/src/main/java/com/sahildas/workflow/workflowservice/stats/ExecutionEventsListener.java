package com.sahildas.workflow.workflowservice.stats;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.contracts.events.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Values are read as plain strings and parsed here, so no class names from the wire are ever
 * used for deserialization. Malformed records go straight to the dead-letter topic.
 */
@Component
@ConditionalOnProperty(prefix = "platform.messaging", name = "broker", havingValue = "kafka", matchIfMissing = true)
public class ExecutionEventsListener {

    private final ObjectMapper objectMapper;
    private final WorkflowStatsService stats;

    public ExecutionEventsListener(ObjectMapper objectMapper, WorkflowStatsService stats) {
        this.objectMapper = objectMapper;
        this.stats = stats;
    }

    @KafkaListener(topics = Topics.EXECUTION_LIFECYCLE, groupId = "workflow-service-stats")
    public void onExecutionEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(record.value(), EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null) {
            throw new IllegalArgumentException("Event envelope missing eventId/eventType at offset " + record.offset());
        }
        stats.apply(envelope);
    }
}
