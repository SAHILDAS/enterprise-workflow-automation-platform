package com.sahildas.workflow.platform.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Selects how outbox events leave the service and how events are consumed.
 *
 * <ul>
 *   <li>{@code kafka}: Kafka topics (local development, self-hosted)</li>
 *   <li>{@code sns}: one SNS topic per logical topic, consumed through SQS queues (AWS)</li>
 *   <li>{@code none}: events stay in the outbox table until a broker is configured</li>
 * </ul>
 */
@ConfigurationProperties("platform.messaging")
public class MessagingProperties {

    public enum Broker { KAFKA, SNS, NONE }

    private Broker broker = Broker.KAFKA;

    private final Aws aws = new Aws();

    private final Sns sns = new Sns();

    private final Sqs sqs = new Sqs();

    public static class Aws {

        /** Region for SNS/SQS; empty = the SDK default chain (AWS_REGION, instance metadata). */
        private String region = "";

        /** Endpoint override for emulators such as LocalStack; empty in AWS. */
        private String endpoint = "";

        /** Static credentials for emulators only; empty = the SDK default chain (instance role). */
        private String accessKey = "";

        private String secretKey = "";

        public String getRegion() {
            return region;
        }

        public void setRegion(String region) {
            this.region = region;
        }

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getAccessKey() {
            return accessKey;
        }

        public void setAccessKey(String accessKey) {
            this.accessKey = accessKey;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }
    }

    public static class Sns {

        /**
         * Topic ARN = prefix + logical topic name with dots replaced by dashes, e.g.
         * {@code arn:aws:sns:ap-south-1:123456789012:workflow-platform-} +
         * {@code execution-lifecycle-events}.
         */
        private String topicArnPrefix = "";

        public String getTopicArnPrefix() {
            return topicArnPrefix;
        }

        public void setTopicArnPrefix(String topicArnPrefix) {
            this.topicArnPrefix = topicArnPrefix;
        }

        public String topicArn(String logicalTopic) {
            return topicArnPrefix + logicalTopic.replace('.', '-');
        }
    }

    public static class Sqs {

        /** Long-poll duration per receive call (max 20 s); also bounds shutdown time. */
        private Duration waitTime = Duration.ofSeconds(20);

        /** Messages fetched per receive call (1-10). */
        private int maxMessages = 10;

        public Duration getWaitTime() {
            return waitTime;
        }

        public void setWaitTime(Duration waitTime) {
            this.waitTime = waitTime;
        }

        public int getMaxMessages() {
            return maxMessages;
        }

        public void setMaxMessages(int maxMessages) {
            this.maxMessages = maxMessages;
        }
    }

    public Broker getBroker() {
        return broker;
    }

    public void setBroker(Broker broker) {
        this.broker = broker;
    }

    public Aws getAws() {
        return aws;
    }

    public Sns getSns() {
        return sns;
    }

    public Sqs getSqs() {
        return sqs;
    }
}
