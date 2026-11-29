package com.sahildas.workflow.platform.messaging.sqs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.events.EventEnvelope;
import com.sahildas.workflow.platform.messaging.MessagingProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

import java.util.List;
import java.util.function.Consumer;

/**
 * Long-polls one SQS queue and hands each event envelope to a handler.
 *
 * <p>A message is deleted only after the handler succeeds. If it throws, the message becomes
 * visible again after the queue's visibility timeout and is retried; after the queue's
 * {@code maxReceiveCount} SQS moves it to the dead-letter queue. Handlers must therefore be
 * idempotent (see {@code IdempotencyGuard}). Accepts both raw-delivered SNS messages and the
 * standard SNS notification wrapper.
 */
public class SqsQueuePoller implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(SqsQueuePoller.class);

    private final String name;
    private final SqsClient sqs;
    private final String queueUrl;
    private final ObjectMapper objectMapper;
    private final Consumer<EventEnvelope> handler;
    private final MessagingProperties.Sqs properties;
    private final Counter processed;
    private final Counter failed;

    private volatile boolean running;
    private Thread worker;

    public SqsQueuePoller(String name, SqsClient sqs, String queueUrl, ObjectMapper objectMapper,
                          Consumer<EventEnvelope> handler, MessagingProperties.Sqs properties,
                          MeterRegistry meters) {
        if (queueUrl == null || queueUrl.isBlank()) {
            throw new IllegalStateException("No SQS queue URL configured for consumer '" + name + "'");
        }
        this.name = name;
        this.sqs = sqs;
        this.queueUrl = queueUrl;
        this.objectMapper = objectMapper;
        this.handler = handler;
        this.properties = properties;
        this.processed = Counter.builder("platform.sqs.messages").tag("consumer", name).tag("outcome", "processed")
                .register(meters);
        this.failed = Counter.builder("platform.sqs.messages").tag("consumer", name).tag("outcome", "failed")
                .register(meters);
    }

    @Override
    public void start() {
        running = true;
        worker = Thread.ofVirtual().name("sqs-" + name).start(this::pollLoop);
        log.info("Consuming SQS queue for '{}'", name);
    }

    @Override
    public void stop(Runnable callback) {
        running = false;
        Thread thread = worker;
        Thread.ofVirtual().start(() -> {
            try {
                if (thread != null) {
                    thread.join(properties.getWaitTime().plusSeconds(5));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                callback.run();
            }
        });
    }

    @Override
    public void stop() {
        stop(() -> { });
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Stop consuming before the rest of the application shuts down. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1000;
    }

    private void pollLoop() {
        long backoffMillis = 1_000;
        while (running) {
            try {
                List<Message> messages = sqs.receiveMessage(ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(Math.max(1, Math.min(10, properties.getMaxMessages())))
                        .waitTimeSeconds((int) Math.min(20, properties.getWaitTime().toSeconds()))
                        .build()).messages();
                messages.forEach(this::handle);
                backoffMillis = 1_000;
            } catch (SdkException e) {
                if (!running) {
                    break;
                }
                log.warn("Receiving from SQS for '{}' failed, retrying in {} ms: {}", name, backoffMillis, e.getMessage());
                sleep(backoffMillis);
                backoffMillis = Math.min(backoffMillis * 2, 60_000);
            }
        }
    }

    void handle(Message message) {
        try {
            EventEnvelope envelope = parse(message.body());
            handler.accept(envelope);
            sqs.deleteMessage(DeleteMessageRequest.builder().queueUrl(queueUrl).receiptHandle(message.receiptHandle()).build());
            processed.increment();
        } catch (Exception e) {
            failed.increment();
            log.warn("Message {} on '{}' failed and will be retried (then dead-lettered): {}",
                    message.messageId(), name, e.toString());
        }
    }

    EventEnvelope parse(String body) throws Exception {
        JsonNode node = objectMapper.readTree(body);
        // Without raw message delivery SNS wraps the payload in a notification document.
        if ("Notification".equals(node.path("Type").asText()) && node.hasNonNull("Message")) {
            node = objectMapper.readTree(node.get("Message").asText());
        }
        EventEnvelope envelope = objectMapper.treeToValue(node, EventEnvelope.class);
        if (envelope.eventId() == null || envelope.eventType() == null) {
            throw new IllegalArgumentException("Message is not an event envelope");
        }
        return envelope;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
