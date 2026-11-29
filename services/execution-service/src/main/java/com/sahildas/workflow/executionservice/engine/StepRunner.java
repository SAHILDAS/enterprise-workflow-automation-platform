package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.repository.WorkflowExecutionRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Runs one claimed step: loads what the handler needs (read-only), calls the handler with no
 * transaction open (it may block on the network for a while), then hands the result to
 * {@link ExecutionProgressor}.
 */
@Component
public class StepRunner {

    private static final Logger log = LoggerFactory.getLogger(StepRunner.class);

    private final Map<StepType, StepHandler> handlers = new EnumMap<>(StepType.class);
    private final WorkflowExecutionRepository executions;
    private final StepExecutionRepository steps;
    private final SnapshotReader snapshots;
    private final ExecutionProgressor progressor;
    private final TransactionTemplate readOnly;
    private final MeterRegistry meters;
    private final Clock clock;

    public StepRunner(List<StepHandler> handlerBeans, WorkflowExecutionRepository executions,
                      StepExecutionRepository steps, SnapshotReader snapshots, ExecutionProgressor progressor,
                      TransactionTemplate transactionTemplate, MeterRegistry meters, Clock clock) {
        handlerBeans.forEach(h -> handlers.put(h.type(), h));
        for (StepType type : StepType.values()) {
            if (!handlers.containsKey(type)) {
                throw new IllegalStateException("No StepHandler registered for " + type);
            }
        }
        this.executions = executions;
        this.steps = steps;
        this.snapshots = snapshots;
        this.progressor = progressor;
        this.readOnly = new TransactionTemplate(transactionTemplate.getTransactionManager());
        this.readOnly.setReadOnly(true);
        this.meters = meters;
        this.clock = clock;
    }

    public void run(StepClaimer.ClaimedStep claimed, String workerId) {
        MDC.put("executionId", claimed.executionId().toString());
        try {
            StepContext context = readOnly.execute(status -> loadContext(claimed));
            if (context == null) {
                return;
            }
            MDC.put("stepKey", context.step().key());
            Timer.Sample sample = Timer.start(meters);
            StepResult result = invoke(context);
            sample.stop(meters.timer("workflow.engine.step.duration",
                    "type", context.step().type().name(), "outcome", outcome(result)));
            progressor.applyResult(claimed.executionId(), claimed.stepId(), workerId, result);
        } catch (Exception e) {
            // The lease will expire and the maintenance job will retry the step.
            log.error("Engine error while running step {} of execution {}", claimed.stepId(), claimed.executionId(), e);
        } finally {
            MDC.remove("executionId");
            MDC.remove("stepKey");
        }
    }

    private StepContext loadContext(StepClaimer.ClaimedStep claimed) {
        WorkflowExecution execution = executions.findById(claimed.executionId()).orElse(null);
        StepExecution step = steps.findById(claimed.stepId()).orElse(null);
        if (execution == null || step == null) {
            return null;
        }
        StepDefinition definition = snapshots.step(execution, step.getStepKey());
        return new StepContext(execution.getId(), execution.getWorkflowId(), definition, step.getAttempt(),
                execution.getContext(), step.getWaitUntil(), clock.instant());
    }

    private StepResult invoke(StepContext context) {
        try {
            return handlers.get(context.step().type()).execute(context);
        } catch (StepFailureException e) {
            return new StepResult.Failure(e.getMessage(), e.isRetryable());
        } catch (Exception e) {
            log.warn("Step {} threw unexpectedly", context.step().key(), e);
            return new StepResult.Failure(e.getClass().getSimpleName() + ": " + e.getMessage(), true);
        }
    }

    private static String outcome(StepResult result) {
        return switch (result) {
            case StepResult.Success s -> "success";
            case StepResult.Failure f -> f.retryable() ? "retryable_failure" : "failure";
            case StepResult.Waiting w -> "waiting";
        };
    }
}
