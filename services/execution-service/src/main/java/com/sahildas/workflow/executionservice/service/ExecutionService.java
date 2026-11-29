package com.sahildas.workflow.executionservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.contracts.events.EventTypes;
import com.sahildas.workflow.executionservice.client.WorkflowDefinitionClient;
import com.sahildas.workflow.executionservice.config.EngineProperties;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.domain.enums.ExecutionStatus;
import com.sahildas.workflow.executionservice.dto.ExecutionDetailResponse;
import com.sahildas.workflow.executionservice.dto.ExecutionResponse;
import com.sahildas.workflow.executionservice.dto.StartExecutionRequest;
import com.sahildas.workflow.executionservice.dto.TimelineEntryResponse;
import com.sahildas.workflow.executionservice.engine.ExecutionTimeline;
import com.sahildas.workflow.executionservice.engine.SnapshotReader;
import com.sahildas.workflow.executionservice.repository.ExecutionEventRepository;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.repository.WorkflowExecutionRepository;
import com.sahildas.workflow.platform.error.ConflictException;
import com.sahildas.workflow.platform.error.FieldProblem;
import com.sahildas.workflow.platform.error.NotFoundException;
import com.sahildas.workflow.platform.error.PlatformException;
import com.sahildas.workflow.platform.error.ServiceUnavailableException;
import com.sahildas.workflow.platform.error.UnprocessableEntityException;
import com.sahildas.workflow.platform.security.CurrentUser;
import com.sahildas.workflow.platform.web.PageResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ExecutionService {

    /** Upper bound for a run's input document. */
    public static final int MAX_INPUT_BYTES = 256 * 1024;

    private static final Logger log = LoggerFactory.getLogger(ExecutionService.class);

    private final WorkflowExecutionRepository executions;
    private final StepExecutionRepository steps;
    private final ExecutionEventRepository events;
    private final WorkflowDefinitionClient definitions;
    private final SnapshotReader snapshots;
    private final ExecutionTimeline timeline;
    private final ExecutionMapper mapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final EngineProperties properties;
    private final Clock clock;

    public ExecutionService(WorkflowExecutionRepository executions, StepExecutionRepository steps,
                            ExecutionEventRepository events, WorkflowDefinitionClient definitions,
                            SnapshotReader snapshots, ExecutionTimeline timeline, ExecutionMapper mapper,
                            ObjectMapper objectMapper, TransactionTemplate transaction, EngineProperties properties,
                            Clock clock) {
        this.executions = executions;
        this.steps = steps;
        this.events = events;
        this.definitions = definitions;
        this.snapshots = snapshots;
        this.timeline = timeline;
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.transaction = transaction;
        this.properties = properties;
        this.clock = clock;
    }

    public record StartResult(ExecutionResponse execution, boolean created) {
    }

    /**
     * Starts a run of the workflow's active (or given) version. With an idempotency key, repeating
     * the call returns the original run instead of starting another one.
     */
    public StartResult start(StartExecutionRequest request, String idempotencyKey) {
        validateInput(request.input());
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (key != null && key.length() > 200) {
            throw new UnprocessableEntityException("invalid-idempotency-key", "Idempotency-Key is too long",
                    List.of(new FieldProblem("Idempotency-Key", "must be at most 200 characters")));
        }
        if (key != null) {
            var existing = executions.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return new StartResult(replay(existing.get(), request), false);
            }
        }

        // Network call outside any transaction.
        WorkflowDefinitionSnapshot snapshot = fetchSnapshot(request);
        String actor = CurrentUser.username();
        try {
            WorkflowExecution execution = transaction.execute(status -> {
                Instant now = clock.instant();
                WorkflowExecution created = WorkflowExecution.start(snapshot, objectMapper.valueToTree(snapshot),
                        request.input(), actor, key, now, now.plus(properties.getExecutionTimeout()));
                executions.saveAndFlush(created);
                steps.save(new StepExecution(created, snapshot.firstStep(), 0, now));
                timeline.milestone(created, null, EventTypes.EXECUTION_STARTED,
                        "Run of '" + snapshot.workflowName() + "' v" + snapshot.versionNumber() + " started by " + actor,
                        actor, now);
                return created;
            });
            log.info("Started execution {} of workflow {} v{}", execution.getId(), snapshot.workflowId(),
                    snapshot.versionNumber());
            return new StartResult(mapper.toResponse(execution), true);
        } catch (DataIntegrityViolationException e) {
            // Lost a race with a concurrent request using the same idempotency key.
            if (key != null) {
                return executions.findByIdempotencyKey(key)
                        .map(existing -> new StartResult(replay(existing, request), false))
                        .orElseThrow(() -> e);
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<ExecutionResponse> list(UUID workflowId, ExecutionStatus status, String initiatedBy,
                                                Pageable pageable) {
        Specification<WorkflowExecution> spec = Specification
                .where(WorkflowExecutionRepository.forWorkflow(workflowId))
                .and(WorkflowExecutionRepository.hasStatus(status))
                .and(WorkflowExecutionRepository.initiatedBy(initiatedBy));
        return PageResponse.of(executions.findAll(spec, pageable), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public ExecutionDetailResponse get(UUID executionId) {
        WorkflowExecution execution = load(executionId);
        return new ExecutionDetailResponse(mapper.toResponse(execution),
                steps.findByExecutionIdOrderBySequenceAscCreatedAtAsc(executionId).stream().map(mapper::toResponse).toList());
    }

    @Transactional(readOnly = true)
    public List<TimelineEntryResponse> timeline(UUID executionId) {
        load(executionId);
        return events.findByExecutionIdOrderByOccurredAtAsc(executionId).stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public ExecutionResponse cancel(UUID executionId, String reason) {
        WorkflowExecution execution = executions.lockById(executionId)
                .orElseThrow(() -> new NotFoundException("Execution", executionId));
        String actor = CurrentUser.username();
        Instant now = clock.instant();
        execution.cancel(reason == null || reason.isBlank() ? "Cancelled by " + actor : reason, now);
        steps.findByExecutionIdOrderBySequenceAscCreatedAtAsc(executionId).forEach(s -> s.cancel(now));
        timeline.milestone(execution, execution.getCurrentStepKey(), EventTypes.EXECUTION_CANCELLED,
                execution.getErrorMessage(), actor, now);
        return mapper.toResponse(execution);
    }

    /** Resumes a FAILED or TIMED_OUT run at the step where it stopped, with a fresh attempt budget. */
    @Transactional
    public ExecutionResponse retry(UUID executionId) {
        WorkflowExecution execution = executions.lockById(executionId)
                .orElseThrow(() -> new NotFoundException("Execution", executionId));
        Instant now = clock.instant();
        execution.reopenForRetry(now, now.plus(properties.getExecutionTimeout()));
        var definition = snapshots.step(execution, execution.getCurrentStepKey());
        steps.save(new StepExecution(execution, definition, steps.maxSequence(executionId) + 1, now));
        timeline.note(execution, definition.key(), "ExecutionRetried",
                "Retrying from step '" + definition.name() + "'", null, CurrentUser.username(), now);
        return mapper.toResponse(execution);
    }

    private WorkflowDefinitionSnapshot fetchSnapshot(StartExecutionRequest request) {
        try {
            WorkflowDefinitionSnapshot snapshot = definitions.fetchSnapshot(request.workflowId(), request.version());
            if (snapshot == null || snapshot.steps().isEmpty()) {
                throw new ConflictException("workflow-not-runnable", "The workflow version has no steps");
            }
            return snapshot;
        } catch (PlatformException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Workflow service unavailable while starting a run of {}: {}", request.workflowId(), e.toString());
            throw new ServiceUnavailableException("The workflow service is unavailable; try again shortly");
        }
    }

    private ExecutionResponse replay(WorkflowExecution existing, StartExecutionRequest request) {
        if (!existing.getWorkflowId().equals(request.workflowId())) {
            throw new ConflictException("idempotency-key-reused",
                    "This Idempotency-Key was already used to start a different workflow");
        }
        return mapper.toResponse(existing);
    }

    private void validateInput(JsonNode input) {
        if (input == null || input.isNull()) {
            return;
        }
        if (!input.isObject()) {
            throw new UnprocessableEntityException("invalid-input", "Run input must be a JSON object",
                    List.of(new FieldProblem("input", "must be a JSON object")));
        }
        if (input.toString().length() > MAX_INPUT_BYTES) {
            throw new UnprocessableEntityException("invalid-input", "Run input is too large",
                    List.of(new FieldProblem("input", "must be at most " + MAX_INPUT_BYTES + " bytes")));
        }
    }

    private WorkflowExecution load(UUID executionId) {
        return executions.findById(executionId).orElseThrow(() -> new NotFoundException("Execution", executionId));
    }
}
