package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.domain.StepExecution;
import com.sahildas.workflow.executionservice.repository.StepExecutionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Claims due steps in one short transaction, so the lease is visible before any step runs. */
@Component
public class StepClaimer {

    private final StepExecutionRepository steps;
    private final Clock clock;

    public StepClaimer(StepExecutionRepository steps, Clock clock) {
        this.steps = steps;
        this.clock = clock;
    }

    @Transactional
    public List<ClaimedStep> claim(String workerId, int limit, Duration lease) {
        if (limit <= 0) {
            return List.of();
        }
        Instant now = clock.instant();
        List<StepExecution> due = steps.lockDue(now, limit);
        due.forEach(step -> step.claim(workerId, now.plus(lease), now));
        return due.stream().map(s -> new ClaimedStep(s.getExecutionId(), s.getId())).toList();
    }

    public record ClaimedStep(UUID executionId, UUID stepId) {
    }
}
