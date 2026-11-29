package com.sahildas.workflow.workflowservice.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.contracts.events.ExecutionLifecycleEvent;
import com.sahildas.workflow.workflowservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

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

/**
 * The AWS transport against LocalStack: outbox -> SNS topic, and SNS -> SQS -> run statistics
 * (deduplicated, tolerant of out-of-order delivery, poison messages dead-lettered).
 */
@IntegrationTest
// Its outbox relay and consumer keep running while the context is cached; close it so they
// cannot take events that belong to later test classes.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SnsSqsEventsIT {

    static final LocalStackContainer LOCALSTACK =
            new LocalStackContainer(DockerImageName.parse("localstack/localstack:4.4"))
                    .withServices(LocalStackContainer.Service.SNS, LocalStackContainer.Service.SQS);
    static final String PREFIX_NAME = "wp-it-";
    static SnsClient sns;
    static SqsClient sqs;
    static String topicArnPrefix;
    static String statsQueueUrl;
    static String statsDlqUrl;
    static String probeQueueUrl;

    static {
        LOCALSTACK.start();
        var credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey()));
        sns = SnsClient.builder().endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion())).credentialsProvider(credentials).build();
        sqs = SqsClient.builder().endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion())).credentialsProvider(credentials).build();

        String workflowTopic = sns.createTopic(b -> b.name(PREFIX_NAME + "workflow-lifecycle-events")).topicArn();
        String executionTopic = sns.createTopic(b -> b.name(PREFIX_NAME + "execution-lifecycle-events")).topicArn();
        topicArnPrefix = workflowTopic.substring(0, workflowTopic.lastIndexOf(':') + 1) + PREFIX_NAME;

        statsDlqUrl = sqs.createQueue(b -> b.queueName(PREFIX_NAME + "stats-dlq")).queueUrl();
        String dlqArn = arn(statsDlqUrl);
        statsQueueUrl = sqs.createQueue(b -> b.queueName(PREFIX_NAME + "stats").attributes(Map.of(
                QueueAttributeName.VISIBILITY_TIMEOUT, "1",
                QueueAttributeName.REDRIVE_POLICY,
                "{\"deadLetterTargetArn\":\"" + dlqArn + "\",\"maxReceiveCount\":\"2\"}"))).queueUrl();
        subscribe(executionTopic, statsQueueUrl);

        probeQueueUrl = sqs.createQueue(b -> b.queueName(PREFIX_NAME + "probe")).queueUrl();
        subscribe(workflowTopic, probeQueueUrl);
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("platform.messaging.broker", () -> "sns");
        registry.add("platform.messaging.aws.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("platform.messaging.aws.region", LOCALSTACK::getRegion);
        registry.add("platform.messaging.aws.access-key", LOCALSTACK::getAccessKey);
        registry.add("platform.messaging.aws.secret-key", LOCALSTACK::getSecretKey);
        registry.add("platform.messaging.sns.topic-arn-prefix", () -> topicArnPrefix);
        registry.add("platform.messaging.sqs.stats-queue-url", () -> statsQueueUrl);
        registry.add("platform.messaging.sqs.wait-time", () -> "1s");
        registry.add("platform.outbox.poll-interval-ms", () -> "200");
        registry.add("platform.outbox.initial-delay-ms", () -> "0");
    }

    private static final ObjectMapper JSON = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    @Autowired
    MockMvc mvc;

    @BeforeAll
    static void ready() {
        assertThat(topicArnPrefix).startsWith("arn:aws:sns:");
    }

    @Test
    void outboxPublishesToSnsAndSqsEventsUpdateStatistics() throws Exception {
        UUID workflowId = createWorkflow();

        // 1. WorkflowCreated reaches SNS (observed through a subscribed probe queue) with attributes.
        List<Message> published = receiveUntil(probeQueueUrl, m -> m.body().contains(workflowId.toString()));
        JsonNode envelope = JSON.readTree(published.getFirst().body());
        assertThat(envelope.get("eventType").asText()).isEqualTo(EventTypes.WORKFLOW_CREATED);

        // 2. Duplicates are counted once; a late "started" never overrides a newer "completed".
        Instant startedAt = Instant.now().minusSeconds(60);
        String started = envelope(EventTypes.EXECUTION_STARTED, workflowId, "RUNNING", startedAt);
        publishExecutionEvent(envelope(EventTypes.EXECUTION_COMPLETED, workflowId, "COMPLETED", Instant.now()));
        publishExecutionEvent(started);
        publishExecutionEvent(started);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            JsonNode workflow = JSON.readTree(mvc.perform(get("/api/v1/workflows/{id}", workflowId))
                    .andReturn().getResponse().getContentAsString());
            assertThat(workflow.at("/stats/runCount").asLong()).isEqualTo(1);
            assertThat(workflow.at("/stats/lastRunStatus").asText()).isEqualTo("COMPLETED");
        });

        // 3. A message that can never be processed ends up in the dead-letter queue.
        sns.publish(b -> b.topicArn(topicArnPrefix + "execution-lifecycle-events").message("{not json"));
        assertThat(receiveUntil(statsDlqUrl, m -> m.body().contains("not json"))).isNotEmpty();
    }

    private UUID createWorkflow() throws Exception {
        String body = mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"SNS " + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JSON.readTree(body).get("id").asText());
    }

    private static void publishExecutionEvent(String envelope) {
        sns.publish(b -> b.topicArn(topicArnPrefix + "execution-lifecycle-events").message(envelope));
    }

    private static String envelope(String type, UUID workflowId, String status, Instant at) throws Exception {
        return JSON.writeValueAsString(new EventEnvelope(UUID.randomUUID(), type, 1, "WorkflowExecution",
                UUID.randomUUID().toString(), at,
                JSON.valueToTree(new ExecutionLifecycleEvent(UUID.randomUUID(), workflowId, 1, status, null, null))));
    }

    private static List<Message> receiveUntil(String queueUrl, java.util.function.Predicate<Message> match) {
        List<Message> found = new ArrayList<>();
        await().atMost(Duration.ofSeconds(30)).until(() -> {
            sqs.receiveMessage(b -> b.queueUrl(queueUrl).waitTimeSeconds(1).maxNumberOfMessages(10))
                    .messages().stream().filter(match).forEach(found::add);
            return !found.isEmpty();
        });
        return found;
    }

    private static void subscribe(String topicArn, String queueUrl) {
        sns.subscribe(b -> b.topicArn(topicArn).protocol("sqs").endpoint(arn(queueUrl))
                .attributes(Map.of("RawMessageDelivery", "true")));
    }

    private static String arn(String queueUrl) {
        return sqs.getQueueAttributes(b -> b.queueUrl(queueUrl).attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes().get(QueueAttributeName.QUEUE_ARN);
    }
}
