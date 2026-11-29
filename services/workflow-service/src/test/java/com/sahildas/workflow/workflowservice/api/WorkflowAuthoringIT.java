package com.sahildas.workflow.workflowservice.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.platform.outbox.OutboxEvent;
import com.sahildas.workflow.platform.outbox.OutboxRepository;
import com.sahildas.workflow.workflowservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class WorkflowAuthoringIT {

    private static final String DEFINITION = """
            {
              "changeNote": "first cut",
              "steps": [
                {"key": "fetch", "name": "Fetch order", "type": "HTTP",
                 "config": {"method": "GET", "url": "https://api.example.com/orders/{{input.orderId}}"},
                 "retryPolicy": {"maxAttempts": 5}, "timeoutSeconds": 10, "next": "check"},
                {"key": "check", "name": "Large order?", "type": "CONDITION",
                 "branches": [{"when": "input.amount > 1000", "next": "approve"}], "next": "notify"},
                {"key": "approve", "name": "Manager approval", "type": "APPROVAL",
                 "config": {"assignees": ["manager"], "expiresAfter": "P2D"}, "next": "notify"},
                {"key": "notify", "name": "Tell the team", "type": "NOTIFICATION",
                 "config": {"channel": "LOG", "message": "Order {{input.orderId}} processed"}}
              ]
            }
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    OutboxRepository outbox;

    @Test
    void authorPublishActivateAndSnapshot() throws Exception {
        UUID id = createWorkflow("Order approval " + UUID.randomUUID());

        // A new workflow comes with draft v1 and cannot run yet.
        mvc.perform(get("/api/v1/workflows/{id}/versions", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].versionNumber").value(1))
                .andExpect(jsonPath("$[0].status").value("DRAFT"));
        mvc.perform(get("/internal/v1/workflows/{id}/snapshot", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("workflow-not-active"));

        // Publishing an empty draft is rejected with field-level errors.
        mvc.perform(post("/api/v1/workflows/{id}/versions/1/publish", id))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("invalid-definition"))
                .andExpect(jsonPath("$.errors[0].field").value("steps"));

        MvcResult saved = mvc.perform(put("/api/v1/workflows/{id}/versions/1/definition", id)
                        .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps.length()").value(4))
                .andExpect(jsonPath("$.steps[0].config.url").value("https://api.example.com/orders/{{input.orderId}}"))
                .andExpect(jsonPath("$.steps[1].branches[0].next").value("approve"))
                .andReturn();
        String etag = saved.getResponse().getHeader(HttpHeaders.ETAG);

        // Saving again replaces the steps (same keys) without unique-key clashes.
        mvc.perform(put("/api/v1/workflows/{id}/versions/1/definition", id)
                        .header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isOk());
        // ...and the old ETag is now stale.
        mvc.perform(put("/api/v1/workflows/{id}/versions/1/definition", id)
                        .header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isPreconditionFailed());

        mvc.perform(post("/api/v1/workflows/{id}/versions/1/validate", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true));

        mvc.perform(post("/api/v1/workflows/{id}/versions/1/publish", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activate\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.version.active").value(true));

        mvc.perform(get("/api/v1/workflows/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.activeVersionNumber").value(1));

        mvc.perform(get("/internal/v1/workflows/{id}/snapshot", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.steps[0].key").value("fetch"))
                .andExpect(jsonPath("$.steps[0].retryPolicy.maxAttempts").value(5));

        // Published versions are frozen.
        mvc.perform(put("/api/v1/workflows/{id}/versions/1/definition", id)
                        .contentType(MediaType.APPLICATION_JSON).content(DEFINITION))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid-state-transition"));

        // A new draft starts as a copy of the published version; only one draft at a time.
        mvc.perform(post("/api/v1/workflows/{id}/versions", id))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version.versionNumber").value(2))
                .andExpect(jsonPath("$.steps.length()").value(4));
        mvc.perform(post("/api/v1/workflows/{id}/versions", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("draft-exists"));

        assertThat(outbox.findAll()).filteredOn(e -> e.getAggregateId().equals(id.toString()))
                .extracting(OutboxEvent::getEventType)
                .contains("WorkflowCreated", "WorkflowVersionPublished", "WorkflowActivated");
    }

    @Test
    void duplicateNamesAreRejectedCaseInsensitively() throws Exception {
        String name = "Invoice sync " + UUID.randomUUID();
        createWorkflow(name);

        mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name.toUpperCase() + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("workflow-name-taken"))
                .andExpect(jsonPath("$.requestId").exists());
    }

    @Test
    void cannotActivateWithoutPublishedVersion() throws Exception {
        UUID id = createWorkflow("Unpublished " + UUID.randomUUID());
        mvc.perform(post("/api/v1/workflows/{id}/activate", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("no-published-version"));
    }

    @Test
    void problemResponsesForBadInput() throws Exception {
        mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-failed"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));

        mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("bad-request"));

        mvc.perform(get("/api/v1/workflows/not-a-uuid"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/workflows/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("workflow-not-found"));

        mvc.perform(get("/api/v1/workflows").param("sort", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-sort"));
    }

    @Test
    void listIsPaginatedAndFilterable() throws Exception {
        String marker = UUID.randomUUID().toString().substring(0, 8);
        for (int i = 0; i < 3; i++) {
            createWorkflow("Paged " + marker + " " + i);
        }
        mvc.perform(get("/api/v1/workflows").param("q", marker).param("size", "2").param("status", "DRAFT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void updateHonoursIfMatch() throws Exception {
        UUID id = createWorkflow("Renamable " + UUID.randomUUID());
        String etag = mvc.perform(get("/api/v1/workflows/{id}", id)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(put("/api/v1/workflows/{id}", id).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Renamed " + id + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG));

        mvc.perform(put("/api/v1/workflows/{id}", id).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Again " + id + "\"}"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.code").value("precondition-failed"));
    }

    private UUID createWorkflow(String name) throws Exception {
        String body = mvc.perform(post("/api/v1/workflows").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new java.util.HashMap<>(java.util.Map.of("name", name)))))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return UUID.fromString(node.get("id").asText());
    }
}
