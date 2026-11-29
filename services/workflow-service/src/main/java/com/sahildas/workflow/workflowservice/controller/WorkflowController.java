package com.sahildas.workflow.workflowservice.controller;

import com.sahildas.workflow.platform.web.ETags;
import com.sahildas.workflow.platform.web.PageResponse;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import com.sahildas.workflow.workflowservice.dto.request.CreateWorkflowRequest;
import com.sahildas.workflow.workflowservice.dto.request.UpdateWorkflowRequest;
import com.sahildas.workflow.workflowservice.dto.response.WorkflowResponse;
import com.sahildas.workflow.workflowservice.service.WorkflowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows")
@Tag(name = "Workflows", description = "Create workflows and control their lifecycle")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping
    @Operation(summary = "Create workflow", description = "Creates a workflow in DRAFT status with an empty draft version 1")
    public ResponseEntity<WorkflowResponse> create(@Valid @RequestBody CreateWorkflowRequest request) {
        WorkflowResponse created = workflowService.create(request);
        return ResponseEntity
                .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").build(created.id()))
                .eTag(ETags.of(created.version()))
                .body(created);
    }

    @GetMapping
    @Operation(summary = "List workflows", description = "Paginated; filter by status and/or name substring")
    public PageResponse<WorkflowResponse> list(
            @RequestParam(required = false) WorkflowStatus status,
            @Parameter(description = "Case-insensitive name search") @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return workflowService.list(status, q, pageable);
    }

    @GetMapping("/{workflowId}")
    @Operation(summary = "Get workflow")
    public ResponseEntity<WorkflowResponse> get(@PathVariable UUID workflowId) {
        return withETag(workflowService.get(workflowId));
    }

    @PutMapping("/{workflowId}")
    @Operation(summary = "Update workflow", description = "Send the ETag from GET as If-Match to avoid overwriting a concurrent change")
    public ResponseEntity<WorkflowResponse> update(
            @PathVariable UUID workflowId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateWorkflowRequest request) {
        return withETag(workflowService.update(workflowId, request, ifMatch));
    }

    @PostMapping("/{workflowId}/activate")
    @Operation(summary = "Activate workflow",
            description = "New runs use the given published version, or the latest published one if omitted")
    public ResponseEntity<WorkflowResponse> activate(
            @PathVariable UUID workflowId,
            @RequestParam(required = false) @Positive Integer version,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return withETag(workflowService.activate(workflowId, version, ifMatch));
    }

    @PostMapping("/{workflowId}/deactivate")
    @Operation(summary = "Deactivate workflow", description = "Stops new runs; runs in flight continue")
    public ResponseEntity<WorkflowResponse> deactivate(
            @PathVariable UUID workflowId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return withETag(workflowService.deactivate(workflowId, ifMatch));
    }

    @PostMapping("/{workflowId}/archive")
    @Operation(summary = "Archive workflow", description = "Permanent. Requires the admin scope when security is enabled")
    public ResponseEntity<WorkflowResponse> archive(
            @PathVariable UUID workflowId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return withETag(workflowService.archive(workflowId, ifMatch));
    }

    private static ResponseEntity<WorkflowResponse> withETag(WorkflowResponse body) {
        return ResponseEntity.ok().eTag(ETags.of(body.version())).body(body);
    }
}
