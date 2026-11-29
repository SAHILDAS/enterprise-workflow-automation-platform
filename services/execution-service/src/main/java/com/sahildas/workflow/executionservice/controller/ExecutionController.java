package com.sahildas.workflow.executionservice.controller;

import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;
import com.sahildas.workflow.executionservice.dto.DecisionRequest;
import com.sahildas.workflow.executionservice.dto.ExecutionDetailResponse;
import com.sahildas.workflow.executionservice.dto.ExecutionResponse;
import com.sahildas.workflow.executionservice.dto.StartExecutionRequest;
import com.sahildas.workflow.executionservice.dto.TimelineEntryResponse;
import com.sahildas.workflow.executionservice.service.ApprovalService;
import com.sahildas.workflow.executionservice.service.ExecutionService;
import com.sahildas.workflow.platform.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/executions")
@Tag(name = "Executions", description = "Start, monitor, cancel and retry workflow runs")
public class ExecutionController {

    private final ExecutionService executionService;
    private final ApprovalService approvalService;

    public ExecutionController(ExecutionService executionService, ApprovalService approvalService) {
        this.executionService = executionService;
        this.approvalService = approvalService;
    }

    @PostMapping
    @Operation(summary = "Start a run",
            description = "Runs the workflow's active version (or `version`). Send an Idempotency-Key header to make "
                    + "retries safe: a repeated key returns the original run with 200 instead of 201.")
    public ResponseEntity<ExecutionResponse> start(
            @Valid @RequestBody StartExecutionRequest request,
            @Parameter(description = "Client-generated unique key, e.g. a UUID")
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        ExecutionService.StartResult result = executionService.start(request, idempotencyKey);
        if (!result.created()) {
            return ResponseEntity.ok(result.execution());
        }
        return ResponseEntity
                .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").build(result.execution().id()))
                .body(result.execution());
    }

    @GetMapping
    @Operation(summary = "List runs", description = "Paginated, newest first")
    public PageResponse<ExecutionResponse> list(
            @RequestParam(required = false) UUID workflowId,
            @RequestParam(required = false) ExecutionStatus status,
            @RequestParam(required = false) String initiatedBy,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return executionService.list(workflowId, status, initiatedBy, pageable);
    }

    @GetMapping("/{executionId}")
    @Operation(summary = "Get a run with its steps")
    public ExecutionDetailResponse get(@PathVariable UUID executionId) {
        return executionService.get(executionId);
    }

    @GetMapping("/{executionId}/timeline")
    @Operation(summary = "Audit timeline of a run")
    public List<TimelineEntryResponse> timeline(@PathVariable UUID executionId) {
        return executionService.timeline(executionId);
    }

    @PostMapping("/{executionId}/cancel")
    @Operation(summary = "Cancel a run", description = "A step already running finishes, but its result is discarded")
    public ExecutionResponse cancel(@PathVariable UUID executionId,
                                    @Valid @RequestBody(required = false) DecisionRequest request) {
        return executionService.cancel(executionId, request == null ? null : request.comment());
    }

    @PostMapping("/{executionId}/retry")
    @Operation(summary = "Retry a failed run", description = "Resumes at the step that failed or timed out")
    public ExecutionResponse retry(@PathVariable UUID executionId) {
        return executionService.retry(executionId);
    }

    @PostMapping("/{executionId}/steps/{stepKey}/approve")
    @Operation(summary = "Approve a pending approval step")
    public ExecutionResponse approve(@PathVariable UUID executionId, @PathVariable String stepKey,
                                     @Valid @RequestBody(required = false) DecisionRequest request) {
        return approvalService.decide(executionId, stepKey, ApprovalService.Decision.APPROVED,
                request == null ? null : request.comment());
    }

    @PostMapping("/{executionId}/steps/{stepKey}/reject")
    @Operation(summary = "Reject a pending approval step")
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.OK)
    public ExecutionResponse reject(@PathVariable UUID executionId, @PathVariable String stepKey,
                                    @Valid @RequestBody(required = false) DecisionRequest request) {
        return approvalService.decide(executionId, stepKey, ApprovalService.Decision.REJECTED,
                request == null ? null : request.comment());
    }
}
