package com.sahildas.workflow.workflowservice.version;

import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.platform.error.ConflictException;
import com.sahildas.workflow.platform.error.FieldProblem;
import com.sahildas.workflow.platform.error.NotFoundException;
import com.sahildas.workflow.platform.error.UnprocessableEntityException;
import com.sahildas.workflow.platform.security.CurrentUser;
import com.sahildas.workflow.platform.web.ETags;
import com.sahildas.workflow.workflowservice.domain.Workflow;
import com.sahildas.workflow.workflowservice.domain.WorkflowVersion;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowStatus;
import com.sahildas.workflow.workflowservice.domain.enums.WorkflowVersionStatus;
import com.sahildas.workflow.workflowservice.dto.request.CreateVersionRequest;
import com.sahildas.workflow.workflowservice.dto.request.PublishVersionRequest;
import com.sahildas.workflow.workflowservice.dto.request.UpdateDefinitionRequest;
import com.sahildas.workflow.workflowservice.dto.response.ValidationResponse;
import com.sahildas.workflow.workflowservice.dto.response.VersionDetailResponse;
import com.sahildas.workflow.workflowservice.dto.response.VersionSummaryResponse;
import com.sahildas.workflow.workflowservice.repository.WorkflowRepository;
import com.sahildas.workflow.workflowservice.repository.WorkflowVersionRepository;
import com.sahildas.workflow.workflowservice.service.WorkflowEvents;
import com.sahildas.workflow.workflowservice.service.WorkflowMapper;
import com.sahildas.workflow.workflowservice.validation.DefinitionValidator;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class WorkflowVersionService {

    private final WorkflowRepository workflows;
    private final WorkflowVersionRepository versions;
    private final WorkflowMapper mapper;
    private final DefinitionValidator validator;
    private final WorkflowEvents events;
    private final EntityManager entityManager;
    private final Clock clock;

    public WorkflowVersionService(WorkflowRepository workflows, WorkflowVersionRepository versions,
                                  WorkflowMapper mapper, DefinitionValidator validator, WorkflowEvents events,
                                  EntityManager entityManager, Clock clock) {
        this.workflows = workflows;
        this.versions = versions;
        this.mapper = mapper;
        this.validator = validator;
        this.events = events;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<VersionSummaryResponse> list(UUID workflowId) {
        loadWorkflow(workflowId);
        return versions.findByWorkflowIdOrderByVersionNumberDesc(workflowId).stream()
                .map(mapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public VersionDetailResponse get(UUID workflowId, int versionNumber) {
        return mapper.toDetail(loadVersion(workflowId, versionNumber));
    }

    public VersionDetailResponse createDraft(UUID workflowId, CreateVersionRequest request) {
        Workflow workflow = loadWorkflow(workflowId);
        workflow.requireNotArchived("create a version of");
        if (versions.existsByWorkflowIdAndStatus(workflowId, WorkflowVersionStatus.DRAFT)) {
            throw new ConflictException("draft-exists",
                    "This workflow already has a draft; edit or publish it first");
        }
        WorkflowVersion source = request != null && request.cloneFrom() != null
                ? loadVersion(workflowId, request.cloneFrom())
                : versions.findFirstByWorkflowIdAndStatusOrderByVersionNumberDesc(workflowId,
                        WorkflowVersionStatus.PUBLISHED).orElse(null);

        Instant now = clock.instant();
        int number = versions.maxVersionNumber(workflowId) + 1;
        String note = request != null && request.changeNote() != null ? request.changeNote()
                : source == null ? null : "Based on version " + source.getVersionNumber();
        WorkflowVersion draft = new WorkflowVersion(workflow, number, note, CurrentUser.username(), now);
        if (source != null) {
            List<StepDefinition> steps = mapper.toDefinitions(source);
            for (int i = 0; i < steps.size(); i++) {
                draft.addStep(mapper.toEntity(draft, i, steps.get(i), now));
            }
        }
        try {
            versions.saveAndFlush(draft);
        } catch (DataIntegrityViolationException ex) {
            // Partial unique index: one draft per workflow.
            throw new ConflictException("draft-exists", "This workflow already has a draft");
        }
        return mapper.toDetail(draft);
    }

    public VersionDetailResponse updateDefinition(UUID workflowId, int versionNumber,
                                                  UpdateDefinitionRequest request, String ifMatch) {
        WorkflowVersion version = loadVersion(workflowId, versionNumber);
        version.getWorkflow().requireNotArchived("edit");
        ETags.requireMatch(ifMatch, version.getLockVersion());

        Instant now = clock.instant();
        version.clearSteps(now);
        // Delete the old rows before inserting new ones with the same keys.
        entityManager.flush();
        for (int i = 0; i < request.steps().size(); i++) {
            version.addStep(mapper.toEntity(version, i, mapper.toDefinition(request.steps().get(i)), now));
        }
        if (request.changeNote() != null) {
            version.updateChangeNote(request.changeNote(), now);
        }
        versions.saveAndFlush(version);
        return mapper.toDetail(version);
    }

    @Transactional(readOnly = true)
    public ValidationResponse validate(UUID workflowId, int versionNumber) {
        return ValidationResponse.of(validator.validate(mapper.toDefinitions(loadVersion(workflowId, versionNumber))));
    }

    /**
     * Freezes the draft. Older published versions become DEPRECATED. With {@code activate},
     * the workflow also switches new runs to this version.
     */
    public VersionDetailResponse publish(UUID workflowId, int versionNumber, PublishVersionRequest request,
                                         String ifMatch) {
        WorkflowVersion version = loadVersion(workflowId, versionNumber);
        Workflow workflow = version.getWorkflow();
        workflow.requireNotArchived("publish");
        ETags.requireMatch(ifMatch, version.getLockVersion());

        List<FieldProblem> problems = validator.validate(mapper.toDefinitions(version));
        if (!problems.isEmpty()) {
            throw new UnprocessableEntityException("invalid-definition",
                    "The workflow definition has " + problems.size() + " problem(s)", problems);
        }

        Instant now = clock.instant();
        String actor = CurrentUser.username();
        for (WorkflowVersion previous : versions.findByWorkflowIdAndStatus(workflowId, WorkflowVersionStatus.PUBLISHED)) {
            previous.deprecate(now);
        }
        version.publish(actor, now);
        events.emit(EventTypes.WORKFLOW_VERSION_PUBLISHED, workflow, versionNumber, actor);

        if (request != null && request.shouldActivate()) {
            workflow.activate(versionNumber, actor, now);
            events.emit(EventTypes.WORKFLOW_ACTIVATED, workflow, versionNumber, actor);
        }
        versions.saveAndFlush(version);
        workflows.saveAndFlush(workflow);
        return mapper.toDetail(version);
    }

    /**
     * Definition the execution service stores on a new run. Only ACTIVE workflows can be run;
     * {@code versionNumber} defaults to the active version and may name any non-draft version.
     */
    @Transactional(readOnly = true)
    public WorkflowDefinitionSnapshot snapshot(UUID workflowId, Integer versionNumber) {
        Workflow workflow = loadWorkflow(workflowId);
        if (workflow.getStatus() != WorkflowStatus.ACTIVE) {
            throw new ConflictException("workflow-not-active",
                    "Workflow '" + workflow.getName() + "' is " + workflow.getStatus() + "; activate it to run it");
        }
        Integer number = versionNumber != null ? versionNumber : workflow.getActiveVersionNumber();
        if (number == null) {
            throw new ConflictException("no-active-version", "Workflow has no active version");
        }
        WorkflowVersion version = loadVersion(workflowId, number);
        if (!version.isRunnable()) {
            throw new ConflictException("version-not-published", "Version " + number + " is a draft");
        }
        return mapper.toSnapshot(version);
    }

    private Workflow loadWorkflow(UUID workflowId) {
        return workflows.findById(workflowId).orElseThrow(() -> new NotFoundException("Workflow", workflowId));
    }

    private WorkflowVersion loadVersion(UUID workflowId, int versionNumber) {
        return versions.findByWorkflowIdAndVersionNumber(workflowId, versionNumber)
                .orElseThrow(() -> new NotFoundException("Workflow version", workflowId + " v" + versionNumber));
    }
}
