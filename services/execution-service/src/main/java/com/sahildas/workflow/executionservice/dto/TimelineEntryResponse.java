package com.sahildas.workflow.executionservice.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record TimelineEntryResponse(UUID id, String stepKey, String type, String message, JsonNode details,
                                    String actor, Instant occurredAt) {
}
