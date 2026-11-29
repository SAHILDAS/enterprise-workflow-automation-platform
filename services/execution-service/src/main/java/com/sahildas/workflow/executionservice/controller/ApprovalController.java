package com.sahildas.workflow.executionservice.controller;

import com.sahildas.workflow.executionservice.dto.ApprovalResponse;
import com.sahildas.workflow.executionservice.service.ApprovalService;
import com.sahildas.workflow.platform.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvals")
@Tag(name = "Approvals", description = "Inbox of runs waiting for a human decision")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @GetMapping
    @Operation(summary = "Pending approvals", description = "Oldest first. Decide via /executions/{id}/steps/{key}/approve|reject")
    public PageResponse<ApprovalResponse> pending(
            @Parameter(description = "Only approvals assigned to this user; 'me' for the caller")
            @RequestParam(required = false) String assignee,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.ASC) Pageable pageable) {
        return approvalService.pending(assignee, pageable);
    }
}
