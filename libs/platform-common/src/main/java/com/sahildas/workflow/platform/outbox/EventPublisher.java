package com.sahildas.workflow.platform.outbox;

/**
 * Delivers one outbox event to the message broker. Must return only after the broker has
 * accepted the event; throwing leaves the event in the outbox to be retried.
 */
public interface EventPublisher {

    void publish(OutboxEvent event) throws Exception;

    /** Short name for logs and metrics, e.g. "kafka". */
    String name();
}
