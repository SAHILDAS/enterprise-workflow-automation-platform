package com.sahildas.workflow.executionservice.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.enums.StepExecutionStatus;
import com.sahildas.workflow.executionservice.engine.EngineMaintenance;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.support.EngineIntegrationTest;
import com.sahildas.workflow.executionservice.support.Workflows;
import com.sahildas.workflow.platform.outbox.OutboxEvent;
import com.sahildas.workflow.platform.outbox.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.sahildas.workflow.executionservice.support.EngineIntegrationTest.Shared.WIREMOCK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 * The step scheduler in this context keeps polling the shared database; close the context
 * afterwards so it cannot claim steps that later test classes (ConcurrentClaimIT) create.
 */
@EngineIntegrationTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExecutionEngineIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    StepExecutionRepository steps;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    EngineMaintenance maintenance;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        Workflows.reset();
    }

    @Test
    void runsHttpConditionApprovalDelayAndNotification() throws Exception {
        String path = "/orders-" + UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(path)).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody("{\"amount\": 5000, \"currency\": \"INR\"}")));
        UUID workflowId = Workflows.publish(List.of(
                Workflows.http("fetch", path, "big", null),
                Workflows.condition("big", "steps.fetch.output.body.amount > 1000", "approve", "notify"),
                Workflows.approval("approve", "{\"assignees\": [\"manager\"], \"instructions\": \"Check the amount\"}", "pause"),
                Workflows.delay("pause", "PT1S", "notify"),
                Workflows.log("notify", "Order {{input.orderId}} for {{steps.fetch.output.body.currency}} done")));

        UUID executionId = start(workflowId, "{\"orderId\": 42}", null);

        awaitStatus(executionId, "WAITING");
        mvc.perform(get("/api/v1/approvals").param("assignee", "manager"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.executionId == '" + executionId + "')].instructions").value("Check the amount"));

        mvc.perform(post("/api/v1/executions/{id}/steps/approve/approve", executionId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\": \"looks fine\"}"))
                .andExpect(status().isOk());

        JsonNode done = awaitStatus(executionId, "COMPLETED");
        assertThat(done.at("/execution/output/message").asText()).isEqualTo("Order 42 for INR done");
        assertThat(done.get("steps")).extracting(s -> s.get("stepKey").asText())
                .containsExactly("fetch", "big", "approve", "pause", "notify");
        assertThat(done.at("/steps/2/approval/decidedBy").asText()).isEqualTo("anonymous");
        assertThat(done.at("/steps/2/output/comment").asText()).isEqualTo("looks fine");

        WIREMOCK.verify(postRequestedFor(urlEqualTo(path))
                .withHeader("X-Order", equalTo("42"))
                .withHeader("Idempotency-Key", matching(executionId + ":fetch:1"))
                .withRequestBody(equalToJson("{\"order\": 42}")));

        mvc.perform(get("/api/v1/executions/{id}/timeline", executionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("ExecutionStarted"))
                .andExpect(jsonPath("$[?(@.type == 'ApprovalRequested')]").exists())
                .andExpect(jsonPath("$[-1:].type").value("ExecutionCompleted"));

        assertThat(outbox.findAll()).filteredOn(e -> e.getAggregateId().equals(executionId.toString()))
                .extracting(OutboxEvent::getEventType)
                .contains("ExecutionStarted", "ApprovalRequested", "ExecutionCompleted");
    }

    @Test
    void retriesThenFailsThenResumesOnManualRetry() throws Exception {
        String path = "/flaky-" + UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(path)).willReturn(aResponse().withStatus(503)));
        UUID workflowId = Workflows.publish(List.of(
                Workflows.http("call", path, "end", new RetryPolicy(2, 100L, 1.0, 100L)),
                Workflows.log("end", "ok")));

        UUID executionId = start(workflowId, "{\"orderId\": 1}", null);
        JsonNode failed = awaitStatus(executionId, "FAILED");
        assertThat(failed.at("/execution/errorMessage").asText()).contains("HTTP 503");
        assertThat(failed.at("/steps/0/attempt").asInt()).isEqualTo(2);
        WIREMOCK.verify(2, postRequestedFor(urlEqualTo(path)));

        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(path)).willReturn(aResponse().withStatus(204)));
        mvc.perform(post("/api/v1/executions/{id}/retry", executionId)).andExpect(status().isOk());

        JsonNode completed = awaitStatus(executionId, "COMPLETED");
        assertThat(completed.get("steps")).extracting(s -> s.get("status").asText())
                .containsExactly("FAILED", "COMPLETED", "COMPLETED");
    }

    @Test
    void clientErrorsAreNotRetried() throws Exception {
        String path = "/bad-" + UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(path)).willReturn(aResponse().withStatus(400)));
        UUID workflowId = Workflows.publish(List.of(Workflows.http("call", path, null, new RetryPolicy(5, 10L, 1.0, 10L))));

        UUID executionId = start(workflowId, "{\"orderId\": 1}", null);
        awaitStatus(executionId, "FAILED");
        WIREMOCK.verify(1, postRequestedFor(urlEqualTo(path)));
    }

    @Test
    void blocksRequestsToInternalAddresses() throws Exception {
        UUID workflowId = Workflows.publish(List.of(
                Workflows.httpUrl("steal", "http://169.254.169.254/latest/meta-data/", null)));

        UUID executionId = start(workflowId, "{}", null);
        JsonNode failed = awaitStatus(executionId, "FAILED");
        assertThat(failed.at("/execution/errorMessage").asText()).contains("private or internal");
    }

    @Test
    void rejectionFailsTheRunByDefault() throws Exception {
        UUID workflowId = Workflows.publish(List.of(
                Workflows.approval("gate", "{}", "end"),
                Workflows.log("end", "never")));
        UUID executionId = start(workflowId, "{}", null);
        awaitStatus(executionId, "WAITING");

        mvc.perform(post("/api/v1/executions/{id}/steps/gate/reject", executionId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"comment\": \"too risky\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.errorMessage").value("Step 'gate' failed: Rejected by anonymous: too risky"));

        // Deciding twice is a conflict, not a silent overwrite.
        mvc.perform(post("/api/v1/executions/{id}/steps/gate/approve", executionId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("no-pending-approval"));
    }

    @Test
    void cancelStopsAWaitingRun() throws Exception {
        UUID workflowId = Workflows.publish(List.of(
                Workflows.delay("sleep", "PT1H", "end"),
                Workflows.log("end", "never")));
        UUID executionId = start(workflowId, "{}", null);
        awaitStatus(executionId, "WAITING");

        mvc.perform(post("/api/v1/executions/{id}/cancel", executionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/v1/executions/{id}/cancel", executionId))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/executions/{id}", executionId))
                .andExpect(jsonPath("$.steps[0].status").value("CANCELLED"));
    }

    @Test
    void idempotencyKeyReturnsTheOriginalRun() throws Exception {
        UUID workflowId = Workflows.publish(List.of(Workflows.delay("sleep", "PT1H", null)));
        String key = UUID.randomUUID().toString();

        UUID first = start(workflowId, "{}", key);
        String second = mvc.perform(post("/api/v1/executions").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(startBody(workflowId, "{}")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(second).get("id").asText()).isEqualTo(first.toString());

        mvc.perform(post("/api/v1/executions").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(startBody(Workflows.publish(List.of(Workflows.log("x", "y"))), "{}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-reused"));
    }

    @Test
    void workflowServiceAnswersArePassedThrough() throws Exception {
        UUID inactive = UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlPathEqualTo("/internal/v1/workflows/" + inactive + "/snapshot"))
                .willReturn(aResponse().withStatus(409).withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"status\":409,\"code\":\"workflow-not-active\",\"detail\":\"Workflow 'x' is INACTIVE\"}")));
        mvc.perform(post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON).content(startBody(inactive, "{}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("workflow-not-active"));

        UUID missing = UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlPathEqualTo("/internal/v1/workflows/" + missing + "/snapshot"))
                .willReturn(aResponse().withStatus(404)));
        mvc.perform(post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON).content(startBody(missing, "{}")))
                .andExpect(status().isNotFound());

        UUID broken = UUID.randomUUID();
        WIREMOCK.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlPathEqualTo("/internal/v1/workflows/" + broken + "/snapshot"))
                .willReturn(aResponse().withStatus(500)));
        mvc.perform(post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON).content(startBody(broken, "{}")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("dependency-unavailable"));
    }

    @Test
    void rejectsNonObjectInput() throws Exception {
        UUID workflowId = Workflows.publish(List.of(Workflows.log("x", "y")));
        mvc.perform(post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON).content(startBody(workflowId, "[1,2]")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("input"));
    }

    @Test
    void recoversStepsWhoseWorkerDied() throws Exception {
        UUID workflowId = Workflows.publish(List.of(Workflows.delay("sleep", "PT1H", null)));
        UUID executionId = start(workflowId, "{}", null);
        awaitStatus(executionId, "WAITING");

        // Simulate a worker that claimed the step and then crashed.
        jdbc.update("UPDATE step_executions SET status = 'RUNNING', locked_by = 'dead-worker', "
                + "locked_until = now() - interval '1 minute', wait_until = now() - interval '1 second' "
                + "WHERE workflow_execution_id = ?", executionId);
        maintenance.run();

        StepExecution step = steps.findByExecutionIdOrderBySequenceAscCreatedAtAsc(executionId).getFirst();
        // DELAY allows one attempt, so a lost worker fails the run (HTTP steps would be retried).
        assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(step.getErrorMessage()).contains("dead-worker");
    }

    private UUID start(UUID workflowId, String input, String idempotencyKey) throws Exception {
        var request = post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON).content(startBody(workflowId, input));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        String body = mvc.perform(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(body).get("id").asText());
    }

    private static String startBody(UUID workflowId, String input) {
        return "{\"workflowId\": \"" + workflowId + "\", \"input\": " + input + "}";
    }

    private JsonNode awaitStatus(UUID executionId, String expected) {
        JsonNode[] last = new JsonNode[1];
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100)).untilAsserted(() -> {
            String body = mvc.perform(get("/api/v1/executions/{id}", executionId)).andReturn().getResponse().getContentAsString();
            last[0] = json.readTree(body);
            assertThat(last[0].at("/execution/status").asText()).isEqualTo(expected);
        });
        return last[0];
    }
}
