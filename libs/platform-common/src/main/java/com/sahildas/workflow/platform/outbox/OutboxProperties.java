package com.sahildas.workflow.platform.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("platform.outbox")
public class OutboxProperties {

    /** Rows claimed per relay run. */
    private int batchSize = 100;

    /** Max time to wait for a Kafka acknowledgement per event. */
    private Duration sendTimeout = Duration.ofSeconds(10);

    /** Published rows older than this are deleted. */
    private Duration retention = Duration.ofDays(7);

    /** Cap for the retry delay after repeated publish failures. */
    private Duration maxBackoff = Duration.ofMinutes(5);

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public Duration getSendTimeout() {
        return sendTimeout;
    }

    public void setSendTimeout(Duration sendTimeout) {
        this.sendTimeout = sendTimeout;
    }

    public Duration getRetention() {
        return retention;
    }

    public void setRetention(Duration retention) {
        this.retention = retention;
    }

    public Duration getMaxBackoff() {
        return maxBackoff;
    }

    public void setMaxBackoff(Duration maxBackoff) {
        this.maxBackoff = maxBackoff;
    }
}
