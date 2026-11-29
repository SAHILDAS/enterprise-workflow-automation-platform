package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import com.sahildas.workflow.executionservice.repository.WorkflowExecutionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Recovers steps whose worker died and times out runs that passed their deadline. */
@Component
@ConditionalOnProperty(prefix = "platform.engine", name = "enabled", havingValue = "true", matchIfMissing = true)
public class EngineMaintenance {

    private static final Logger log = LoggerFactory.getLogger(EngineMaintenance.class);

    private final StepExecutionRepository steps;
    private final WorkflowExecutionRepository executions;
    private final ExecutionProgressor progressor;
    private final Clock clock;

    public EngineMaintenance(StepExecutionRepository steps, WorkflowExecutionRepository executions,
                             ExecutionProgressor progressor, Clock clock) {
        this.steps = steps;
        this.executions = executions;
        this.progressor = progressor;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${platform.engine.maintenance-interval:30s}", initialDelayString = "10s")
    public void run() {
        recoverExpiredLeases();
        timeOutOverdueRuns();
    }

    void recoverExpiredLeases() {
        steps.findExpiredLeases(clock.instant(), Limit.of(100)).forEach(step -> {
            try {
                progressor.recoverExpiredLease(step.getExecutionId(), step.getId());
            } catch (Exception e) {
                log.warn("Could not recover step {}: {}", step.getId(), e.getMessage());
            }
        });
    }

    void timeOutOverdueRuns() {
        executions.findPastDeadline(clock.instant(), Limit.of(100)).forEach(id -> {
            try {
                progressor.timeOut(id);
            } catch (Exception e) {
                log.warn("Could not time out execution {}: {}", id, e.getMessage());
            }
        });
    }
}
