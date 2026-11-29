package com.sahildas.workflow.workflowservice.controller;

import com.sahildas.workflow.platform.web.ETags;
import com.sahildas.workflow.workflowservice.dto.request.CreateVersionRequest;
import com.sahildas.workflow.workflowservice.dto.request.PublishVersionRequest;
import com.sahildas.workflow.workflowservice.dto.request.UpdateDefinitionRequest;
import com.sahildas.workflow.workflowservice.dto.response.ValidationResponse;
import com.sahildas.workflow.workflowservice.dto.response.VersionDetailResponse;
import com.sahildas.workflow.workflowservice.dto.response.VersionSummaryResponse;
import com.sahildas.workflow.workflowservice.version.WorkflowVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows/{workflowId}/versions")
@Tag(name = "Workflow versions", description = "Author steps in a draft, validate, and publish")
public class WorkflowVersionController {

    private final WorkflowVersionService versionService;

    public WorkflowVersionController(WorkflowVersionService versionService) {
        this.versionService = versionService;
    }

    @GetMapping
    @Operation(summary = "List versions", description = "Newest first")
    public List<VersionSummaryResponse> list(@PathVariable UUID workflowId) {
        return versionService.list(workflowId);
    }

    @PostMapping
    @Operation(summary = "Create draft version",
            description = "Copies the steps of cloneFrom (default: latest published). Only one draft may exist.")
    public ResponseEntity<VersionDetailResponse> createDraft(
            @PathVariable UUID workflowId,
            @Valid @RequestBody(required = false) CreateVersionRequest request) {
        return withETag(HttpStatus.CREATED, versionService.createDraft(workflowId, request));
    }

    @GetMapping("/{versionNumber}")
    @Operation(summary = "Get version with steps")
    public ResponseEntity<VersionDetailResponse> get(@PathVariable UUID workflowId, @PathVariable int versionNumber) {
        return withETag(HttpStatus.OK, versionService.get(workflowId, versionNumber));
    }

    @PutMapping("/{versionNumber}/definition")
    @Operation(summary = "Replace draft steps",
            description = "Replaces every step of a draft. Incomplete drafts are accepted; use validate to check.")
    public ResponseEntity<VersionDetailResponse> updateDefinition(
            @PathVariable UUID workflowId,
            @PathVariable int versionNumber,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateDefinitionRequest request) {
        return withETag(HttpStatus.OK, versionService.updateDefinition(workflowId, versionNumber, request, ifMatch));
    }

    @PostMapping("/{versionNumber}/validate")
    @Operation(summary = "Validate version", description = "Lists every problem that would block publishing")
    public ValidationResponse validate(@PathVariable UUID workflowId, @PathVariable int versionNumber) {
        return versionService.validate(workflowId, versionNumber);
    }

    @PostMapping("/{versionNumber}/publish")
    @Operation(summary = "Publish version",
            description = "Freezes the draft (422 with errors if invalid). activate=true also makes it the active version.")
    public ResponseEntity<VersionDetailResponse> publish(
            @PathVariable UUID workflowId,
            @PathVariable int versionNumber,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestBody(required = false) PublishVersionRequest request) {
        return withETag(HttpStatus.OK, versionService.publish(workflowId, versionNumber, request, ifMatch));
    }

    private static ResponseEntity<VersionDetailResponse> withETag(HttpStatus status, VersionDetailResponse body) {
        return ResponseEntity.status(status).eTag(ETags.of(body.version().lockVersion())).body(body);
    }
}
