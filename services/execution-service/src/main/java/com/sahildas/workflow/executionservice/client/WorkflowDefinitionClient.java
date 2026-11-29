package com.sahildas.workflow.executionservice.client;

import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.platform.error.ConflictException;
import com.sahildas.workflow.platform.error.NotFoundException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.UUID;

/**
 * Fetches a runnable definition from the workflow service. 404/409 are business answers and are
 * returned as-is; network errors and 5xx are retried and then trip the circuit breaker
 * (see resilience4j.* in application.yml).
 */
@Component
public class WorkflowDefinitionClient {

    private final RestClient restClient;

    public WorkflowDefinitionClient(RestClient workflowServiceRestClient) {
        this.restClient = workflowServiceRestClient;
    }

    @Retry(name = "workflowService")
    @CircuitBreaker(name = "workflowService")
    public WorkflowDefinitionSnapshot fetchSnapshot(UUID workflowId, Integer versionNumber) {
        try {
            return restClient.get()
                    .uri(uri -> {
                        uri.path("/internal/v1/workflows/{id}/snapshot");
                        if (versionNumber != null) {
                            uri.queryParam("version", versionNumber);
                        }
                        return uri.build(workflowId);
                    })
                    .retrieve()
                    .body(WorkflowDefinitionSnapshot.class);
        } catch (HttpClientErrorException e) {
            ProblemDetail problem = e.getResponseBodyAs(ProblemDetail.class);
            String detail = problem != null && problem.getDetail() != null ? problem.getDetail() : e.getStatusText();
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                throw new NotFoundException("Workflow", versionNumber == null ? workflowId : workflowId + " v" + versionNumber);
            }
            if (e.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                Object code = problem == null || problem.getProperties() == null ? null : problem.getProperties().get("code");
                throw new ConflictException(code == null ? "workflow-not-runnable" : code.toString(), detail);
            }
            throw new IllegalStateException("Workflow service rejected the request: " + e.getStatusCode() + " " + detail, e);
        }
    }
}
