package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.config.EngineProperties;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Polls the step queue and runs claimed steps on virtual threads, never more than
 * {@code max-concurrency} at once. Any number of instances can run side by side.
 */
@Component
@ConditionalOnProperty(prefix = "platform.engine", name = "enabled", havingValue = "true", matchIfMissing = true)
public class StepScheduler {

    private static final Logger log = LoggerFactory.getLogger(StepScheduler.class);

    private final StepClaimer claimer;
    private final StepRunner runner;
    private final EngineProperties properties;
    private final Semaphore permits;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean stopping;

    public StepScheduler(StepClaimer claimer, StepRunner runner, EngineProperties properties, MeterRegistry meters) {
        this.claimer = claimer;
        this.runner = runner;
        this.properties = properties;
        this.permits = new Semaphore(properties.getMaxConcurrency());
        Gauge.builder("workflow.engine.steps.in_flight", permits,
                p -> properties.getMaxConcurrency() - p.availablePermits()).register(meters);
        log.info("Step scheduler started as worker '{}' (max {} concurrent steps)",
                properties.getWorkerId(), properties.getMaxConcurrency());
    }

    @Scheduled(fixedDelayString = "${platform.engine.poll-interval:1s}", initialDelayString = "${platform.engine.initial-delay:2s}")
    public void poll() {
        if (stopping) {
            return;
        }
        int capacity = Math.min(properties.getBatchSize(), permits.availablePermits());
        if (capacity == 0) {
            return;
        }
        List<StepClaimer.ClaimedStep> claimed;
        try {
            claimed = claimer.claim(properties.getWorkerId(), capacity, properties.getLease());
        } catch (Exception e) {
            log.warn("Could not claim steps: {}", e.getMessage());
            return;
        }
        for (StepClaimer.ClaimedStep step : claimed) {
            permits.acquireUninterruptibly();
            workers.submit(() -> {
                try {
                    runner.run(step, properties.getWorkerId());
                } finally {
                    permits.release();
                }
            });
        }
    }

    /** Lets in-flight steps finish on shutdown; anything still running is retried after its lease. */
    @PreDestroy
    void shutdown() throws InterruptedException {
        stopping = true;
        workers.shutdown();
        if (!workers.awaitTermination(25, TimeUnit.SECONDS)) {
            log.warn("Steps still running at shutdown; they will be retried when their lease expires");
            workers.shutdownNow();
        }
    }
}
