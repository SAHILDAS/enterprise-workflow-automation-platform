package com.sahildas.workflow.platform.messaging.sns;

import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.platform.messaging.MessagingProperties;
import com.sahildas.workflow.platform.outbox.EventPublisher;
import com.sahildas.workflow.platform.outbox.OutboxEvent;
import com.sahildas.workflow.platform.outbox.OutboxWriter;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.util.Map;

/**
 * Publishes each event to the SNS topic for its logical topic. The message body is the
 * {@link EventEnvelope} JSON; event type and id are also sent as message attributes so
 * subscriptions can filter without parsing the body.
 */
public class SnsEventPublisher implements EventPublisher {

    private final SnsClient sns;
    private final MessagingProperties.Sns properties;

    public SnsEventPublisher(SnsClient sns, MessagingProperties.Sns properties) {
        if (properties.getTopicArnPrefix() == null || properties.getTopicArnPrefix().isBlank()) {
            throw new IllegalStateException(
                    "platform.messaging.sns.topic-arn-prefix (SNS_TOPIC_ARN_PREFIX) must be set when the broker is sns");
        }
        this.sns = sns;
        this.properties = properties;
    }

    @Override
    public void publish(OutboxEvent event) {
        sns.publish(PublishRequest.builder()
                .topicArn(properties.topicArn(event.getTopic()))
                .message(event.getEnvelope().toString())
                .messageAttributes(Map.of(
                        EventEnvelope.HEADER_EVENT_TYPE, attribute(event.getEventType()),
                        EventEnvelope.HEADER_EVENT_ID, attribute(event.getId().toString()),
                        EventEnvelope.HEADER_SCHEMA_VERSION, attribute(String.valueOf(OutboxWriter.SCHEMA_VERSION))))
                .build());
    }

    @Override
    public String name() {
        return "sns";
    }

    private static MessageAttributeValue attribute(String value) {
        return MessageAttributeValue.builder().dataType("String").stringValue(value).build();
    }
}
