package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.executionservice.engine.StepFailureException;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** Null-safe readers for step config. */
final class Config {

    private Config() {
    }

    static String text(JsonNode config, String name, String fallback) {
        if (config == null || !config.hasNonNull(name)) {
            return fallback;
        }
        return config.get(name).asText();
    }

    static String upper(JsonNode config, String name, String fallback) {
        return text(config, name, fallback).toUpperCase(Locale.ROOT);
    }

    static String required(JsonNode config, String name) {
        String value = text(config, name, null);
        if (value == null || value.isBlank()) {
            throw StepFailureException.permanent("Step config is missing '" + name + "'");
        }
        return value;
    }

    static Duration duration(JsonNode config, String name) {
        String value = text(config, name, null);
        if (value == null) {
            return null;
        }
        try {
            return Duration.parse(value);
        } catch (DateTimeParseException e) {
            throw StepFailureException.permanent("'" + name + "' is not an ISO-8601 duration: " + value);
        }
    }
}
