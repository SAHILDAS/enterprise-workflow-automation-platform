package com.sahildas.workflow.workflowservice.stats;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.platform.messaging.MessagingProperties;
import com.sahildas.workflow.platform.messaging.sqs.SqsQueuePoller;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * With the SNS broker, execution events reach this service through an SQS queue subscribed to
 * the execution lifecycle topic (see infrastructure/aws/terraform/messaging.tf).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "platform.messaging", name = "broker", havingValue = "sns")
public class StatsQueueConfiguration {

    @Bean
    SqsQueuePoller executionEventsQueuePoller(SqsClient sqs, ObjectMapper objectMapper, WorkflowStatsService stats,
                                              MessagingProperties properties, MeterRegistry meters,
                                              @Value("${platform.messaging.sqs.stats-queue-url:}") String queueUrl) {
        return new SqsQueuePoller("workflow-stats", sqs, queueUrl, objectMapper, stats::apply, properties.getSqs(),
                meters);
    }
}
