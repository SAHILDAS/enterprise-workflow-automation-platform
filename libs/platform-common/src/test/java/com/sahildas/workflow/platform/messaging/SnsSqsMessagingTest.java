package com.sahildas.workflow.platform.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.platform.messaging.sns.SnsEventPublisher;
import com.sahildas.workflow.platform.messaging.sqs.SqsQueuePoller;
import com.sahildas.workflow.platform.outbox.OutboxEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SnsSqsMessagingTest {

    private static final ObjectMapper JSON = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    @Test
    void topicArnIsPrefixPlusDashedTopicName() {
        MessagingProperties.Sns sns = new MessagingProperties.Sns();
        sns.setTopicArnPrefix("arn:aws:sns:ap-south-1:123456789012:workflow-platform-");
        assertThat(sns.topicArn("execution.lifecycle.events"))
                .isEqualTo("arn:aws:sns:ap-south-1:123456789012:workflow-platform-execution-lifecycle-events");
    }

    @Test
    void snsPublisherSendsEnvelopeWithAttributes() {
        MessagingProperties.Sns properties = new MessagingProperties.Sns();
        properties.setTopicArnPrefix("arn:aws:sns:ap-south-1:1:wp-");
        SnsClient sns = mock(SnsClient.class);
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), "svc", "workflow.lifecycle.events", "Workflow", "w1",
                "WorkflowCreated", JSON.createObjectNode().put("eventType", "WorkflowCreated"), Instant.now());

        new SnsEventPublisher(sns, properties).publish(event);

        ArgumentCaptor<PublishRequest> request = ArgumentCaptor.forClass(PublishRequest.class);
        verify(sns).publish(request.capture());
        assertThat(request.getValue().topicArn()).isEqualTo("arn:aws:sns:ap-south-1:1:wp-workflow-lifecycle-events");
        assertThat(request.getValue().message()).contains("WorkflowCreated");
        assertThat(request.getValue().messageAttributes().get("eventType").stringValue()).isEqualTo("WorkflowCreated");
        assertThat(request.getValue().messageAttributes().get("eventId").stringValue()).isEqualTo(event.getId().toString());
    }

    @Test
    void snsPublisherRequiresATopicPrefix() {
        assertThatThrownBy(() -> new SnsEventPublisher(mock(SnsClient.class), new MessagingProperties.Sns()))
                .hasMessageContaining("SNS_TOPIC_ARN_PREFIX");
    }

    @Test
    void pollerAcceptsRawAndWrappedSnsMessagesAndDeletesOnlyOnSuccess() throws Exception {
        SqsClient sqs = mock(SqsClient.class);
        List<EventEnvelope> handled = new ArrayList<>();
        SqsQueuePoller poller = new SqsQueuePoller("test", sqs, "https://sqs/q", JSON, handled::add,
                new MessagingProperties.Sqs(), new SimpleMeterRegistry());
        Method handle = SqsQueuePoller.class.getDeclaredMethod("handle", Message.class);
        handle.setAccessible(true);

        String raw = JSON.writeValueAsString(new EventEnvelope(UUID.randomUUID(), "ExecutionStarted", 1, "X", "1",
                Instant.now(), JSON.createObjectNode()));
        ObjectNode wrapped = JSON.createObjectNode().put("Type", "Notification").put("Message", raw);

        handle.invoke(poller, Message.builder().messageId("1").receiptHandle("r1").body(raw).build());
        handle.invoke(poller, Message.builder().messageId("2").receiptHandle("r2").body(wrapped.toString()).build());
        assertThat(handled).hasSize(2).allSatisfy(e -> assertThat(e.eventType()).isEqualTo("ExecutionStarted"));

        SqsClient failingSqs = mock(SqsClient.class);
        SqsQueuePoller failing = new SqsQueuePoller("test", failingSqs, "https://sqs/q", JSON,
                e -> { throw new IllegalStateException("boom"); }, new MessagingProperties.Sqs(), new SimpleMeterRegistry());
        handle.invoke(failing, Message.builder().messageId("3").receiptHandle("r3").body(raw).build());
        handle.invoke(failing, Message.builder().messageId("4").receiptHandle("r4").body("{not json").build());
        verify(failingSqs, never()).deleteMessage(any(DeleteMessageRequest.class));
    }
}
