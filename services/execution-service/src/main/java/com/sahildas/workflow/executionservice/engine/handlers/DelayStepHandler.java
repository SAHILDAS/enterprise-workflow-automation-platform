package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.executionservice.engine.StepContext;
import com.sahildas.workflow.executionservice.engine.StepFailureException;
import com.sahildas.workflow.executionservice.engine.StepHandler;
import com.sahildas.workflow.executionservice.engine.StepResult;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Config: {@code duration} (ISO-8601, e.g. PT10M). Survives restarts: the wake-up time is stored. */
@Component
public class DelayStepHandler implements StepHandler {

    private final ObjectMapper objectMapper;

    public DelayStepHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public StepType type() {
        return StepType.DELAY;
    }

    @Override
    public StepResult execute(StepContext context) {
        if (!context.isResumed()) {
            Duration duration = Config.duration(context.config(), "duration");
            if (duration == null || duration.isNegative()) {
                throw StepFailureException.permanent("DELAY step needs a positive 'duration'");
            }
            return new StepResult.Waiting(context.now().plus(duration), false);
        }
        if (context.now().isBefore(context.waitUntil())) {
            return new StepResult.Waiting(context.waitUntil(), false);
        }
        return StepResult.Success.of(objectMapper.createObjectNode().put("wokeAt", context.now().toString()));
    }
}
