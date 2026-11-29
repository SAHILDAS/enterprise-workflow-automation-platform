package com.sahildas.workflow.executionservice.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;

import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

/** Builders for definitions served by the fake workflow service. */
public final class Workflows {

    private static final ObjectMapper JSON = new ObjectMapper();

    private Workflows() {
    }

    public static UUID publish(List<StepDefinition> steps) {
        UUID workflowId = UUID.randomUUID();
        WorkflowDefinitionSnapshot snapshot = new WorkflowDefinitionSnapshot(workflowId, "wf-" + workflowId, UUID.randomUUID(), 1, steps);
        try {
            EngineIntegrationTest.Shared.WIREMOCK.stubFor(get(urlPathEqualTo("/internal/v1/workflows/" + workflowId + "/snapshot"))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json")
                            .withBody(JSON.writeValueAsString(snapshot))));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return workflowId;
    }

    public static StepDefinition http(String key, String path, String next, RetryPolicy retry) {
        return new StepDefinition(key, key, StepType.HTTP, config("""
                {"method": "POST", "url": "%s%s", "headers": {"X-Order": "{{input.orderId}}"},
                 "body": {"order": "{{input.orderId}}"}}
                """.formatted(EngineIntegrationTest.Shared.WIREMOCK.baseUrl(), path)), retry, 5, next, List.of());
    }

    public static StepDefinition httpUrl(String key, String url, String next) {
        return new StepDefinition(key, key, StepType.HTTP, config("{\"url\": \"" + url + "\"}"),
                RetryPolicy.none(), 5, next, List.of());
    }

    public static StepDefinition condition(String key, String when, String then, String otherwise) {
        return new StepDefinition(key, key, StepType.CONDITION, null, null, null, otherwise, List.of(new Branch(when, then)));
    }

    public static StepDefinition approval(String key, String config, String next) {
        return new StepDefinition(key, key, StepType.APPROVAL, config(config), null, null, next, List.of());
    }

    public static StepDefinition delay(String key, String duration, String next) {
        return new StepDefinition(key, key, StepType.DELAY, config("{\"duration\": \"" + duration + "\"}"), null, null, next, List.of());
    }

    public static StepDefinition log(String key, String message) {
        return new StepDefinition(key, key, StepType.NOTIFICATION,
                config("{\"channel\": \"LOG\", \"message\": \"" + message + "\"}"), null, null, null, List.of());
    }

    public static void reset() {
        WireMock.configureFor(EngineIntegrationTest.Shared.WIREMOCK.port());
    }

    private static JsonNode config(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
