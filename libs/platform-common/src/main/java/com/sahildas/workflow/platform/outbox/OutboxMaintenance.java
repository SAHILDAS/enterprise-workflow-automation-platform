package com.sahildas.workflow.platform.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Deletes published events after the retention period. */
public class OutboxMaintenance {

    private static final Logger log = LoggerFactory.getLogger(OutboxMaintenance.class);

    private final OutboxRepository repository;
    private final OutboxProperties properties;
    private final Clock clock;
    private final String source;

    public OutboxMaintenance(OutboxRepository repository, OutboxProperties properties, Clock clock, String source) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
        this.source = source;
    }

    @Scheduled(cron = "${platform.outbox.cleanup-cron:0 17 * * * *}")
    @Transactional
    public void purgePublished() {
        int deleted = repository.deletePublishedBefore(source, clock.instant().minus(properties.getRetention()));
        if (deleted > 0) {
            log.info("Purged {} published outbox events", deleted);
        }
    }
}
