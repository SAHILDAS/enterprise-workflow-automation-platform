package com.sahildas.workflow.workflowservice.controller;

import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.workflowservice.version.WorkflowVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Service-to-service API used by the execution service when a run starts. */
@RestController
@RequestMapping("/internal/v1/workflows")
@Tag(name = "Internal", description = "Used by the execution service")
public class InternalWorkflowController {

    private final WorkflowVersionService versionService;

    public InternalWorkflowController(WorkflowVersionService versionService) {
        this.versionService = versionService;
    }

    @GetMapping("/{workflowId}/snapshot")
    @Operation(summary = "Runnable definition snapshot", description = "409 if the workflow is not ACTIVE")
    public WorkflowDefinitionSnapshot snapshot(@PathVariable UUID workflowId,
                                               @RequestParam(required = false) Integer version) {
        return versionService.snapshot(workflowId, version);
    }
}
