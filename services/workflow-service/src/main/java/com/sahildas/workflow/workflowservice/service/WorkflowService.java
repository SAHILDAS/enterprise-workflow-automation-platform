package com.sahildas.workflow.workflowservice.service;

import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.platform.error.ConflictException;
import com.sahildas.workflow.platform.error.NotFoundException;
import com.sahildas.workflow.platform.security.CurrentUser;
import com.sahildas.workflow.platform.web.ETags;
import com.sahildas.workflow.platform.web.PageResponse;
import com.sahildas.workflow.workflowservice.domain.Workflow;
import com.sahildas.workflow.workflowservice.domain.WorkflowVersion;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;
import com.sahildas.workflow.workflowservice.dto.request.CreateWorkflowRequest;
import com.sahildas.workflow.workflowservice.dto.request.UpdateWorkflowRequest;
import com.sahildas.workflow.workflowservice.dto.response.WorkflowResponse;
import com.sahildas.workflow.workflowservice.exception.WorkflowAlreadyExistsException;
import com.sahildas.workflow.workflowservice.repository.WorkflowRepository;
import com.sahildas.workflow.workflowservice.repository.WorkflowVersionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
@Transactional
public class WorkflowService {

    private final WorkflowRepository workflows;
    private final WorkflowVersionRepository versions;
    private final WorkflowMapper mapper;
    private final WorkflowEvents events;
    private final Clock clock;

    public WorkflowService(WorkflowRepository workflows, WorkflowVersionRepository versions, WorkflowMapper mapper,
                           WorkflowEvents events, Clock clock) {
        this.workflows = workflows;
        this.versions = versions;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    /** Creates the workflow together with an empty draft version 1 ready for editing. */
    public WorkflowResponse create(CreateWorkflowRequest request) {
        String name = request.name().trim();
        if (workflows.existsByNameIgnoreCase(name)) {
            throw new WorkflowAlreadyExistsException(name);
        }
        String actor = CurrentUser.username();
        Instant now = clock.instant();
        Workflow workflow = new Workflow(name, request.description(), actor, now);
        try {
            workflows.saveAndFlush(workflow);
        } catch (DataIntegrityViolationException ex) {
            // Unique index on lower(name) caught a concurrent create.
            throw new WorkflowAlreadyExistsException(name);
        }
        versions.save(new WorkflowVersion(workflow, 1, "Initial draft", actor, now));
        events.emit(EventTypes.WORKFLOW_CREATED, workflow, null, actor);
        return mapper.toResponse(workflow);
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowResponse> list(WorkflowStatus status, String query, Pageable pageable) {
        Specification<Workflow> spec = Specification
                .where(WorkflowRepository.hasStatus(status))
                .and(WorkflowRepository.nameContains(query));
        return PageResponse.of(workflows.findAll(spec, pageable), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public WorkflowResponse get(UUID workflowId) {
        return mapper.toResponse(load(workflowId));
    }

    public WorkflowResponse update(UUID workflowId, UpdateWorkflowRequest request, String ifMatch) {
        Workflow workflow = load(workflowId);
        ETags.requireMatch(ifMatch, workflow.getVersion());
        String name = request.name().trim();
        if (!workflow.getName().equalsIgnoreCase(name) && workflows.existsByNameIgnoreCase(name)) {
            throw new WorkflowAlreadyExistsException(name);
        }
        workflow.rename(name, request.description(), CurrentUser.username(), clock.instant());
        try {
            workflows.saveAndFlush(workflow);
        } catch (DataIntegrityViolationException ex) {
            throw new WorkflowAlreadyExistsException(name);
        }
        return mapper.toResponse(workflow);
    }

    /**
     * Makes {@code versionNumber} (default: latest published) the version new runs use and
     * activates the workflow.
     */
    public WorkflowResponse activate(UUID workflowId, Integer versionNumber, String ifMatch) {
        Workflow workflow = load(workflowId);
        ETags.requireMatch(ifMatch, workflow.getVersion());
        WorkflowVersion version = versionNumber != null
                ? versions.findByWorkflowIdAndVersionNumber(workflowId, versionNumber)
                        .orElseThrow(() -> new NotFoundException("Workflow version", workflowId + " v" + versionNumber))
                : versions.findFirstByWorkflowIdAndStatusOrderByVersionNumberDesc(workflowId,
                                WorkflowVersionStatus.PUBLISHED)
                        .orElseThrow(() -> new ConflictException("no-published-version",
                                "Publish a version before activating the workflow"));
        if (!version.isRunnable()) {
            throw new ConflictException("version-not-published",
                    "Version " + version.getVersionNumber() + " is a draft; publish it first");
        }
        String actor = CurrentUser.username();
        workflow.activate(version.getVersionNumber(), actor, clock.instant());
        workflows.saveAndFlush(workflow);
        events.emit(EventTypes.WORKFLOW_ACTIVATED, workflow, version.getVersionNumber(), actor);
        return mapper.toResponse(workflow);
    }

    public WorkflowResponse deactivate(UUID workflowId, String ifMatch) {
        Workflow workflow = load(workflowId);
        ETags.requireMatch(ifMatch, workflow.getVersion());
        String actor = CurrentUser.username();
        workflow.deactivate(actor, clock.instant());
        workflows.saveAndFlush(workflow);
        events.emit(EventTypes.WORKFLOW_DEACTIVATED, workflow, workflow.getActiveVersionNumber(), actor);
        return mapper.toResponse(workflow);
    }

    /** Archiving is permanent: no new runs and no edits. Runs already in flight finish normally. */
    public WorkflowResponse archive(UUID workflowId, String ifMatch) {
        Workflow workflow = load(workflowId);
        ETags.requireMatch(ifMatch, workflow.getVersion());
        String actor = CurrentUser.username();
        workflow.archive(actor, clock.instant());
        workflows.saveAndFlush(workflow);
        events.emit(EventTypes.WORKFLOW_ARCHIVED, workflow, workflow.getActiveVersionNumber(), actor);
        return mapper.toResponse(workflow);
    }

    Workflow load(UUID workflowId) {
        return workflows.findById(workflowId).orElseThrow(() -> new NotFoundException("Workflow", workflowId));
    }
}
