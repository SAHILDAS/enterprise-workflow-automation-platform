package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.executionservice.engine.StepContext;
import com.sahildas.workflow.executionservice.engine.StepHandler;
import com.sahildas.workflow.executionservice.engine.StepResult;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Config: {@code assignees} (user names; empty = anyone with approvals:decide),
 * {@code instructions}, {@code expiresAfter} (ISO-8601), {@code onExpiry} (APPROVE|REJECT,
 * default REJECT), {@code rejectAction} (FAIL|CONTINUE, default FAIL).
 *
 * <p>The first run parks the step; decisions arrive through the approvals API
 * ({@code ApprovalService}). This handler only runs again if the approval expires.
 */
@Component
public class ApprovalStepHandler implements StepHandler {

    private final ObjectMapper objectMapper;

    public ApprovalStepHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public StepType type() {
        return StepType.APPROVAL;
    }

    @Override
    public StepResult execute(StepContext context) {
        if (!context.isResumed()) {
            Duration expiresAfter = Config.duration(context.config(), "expiresAfter");
            return new StepResult.Waiting(expiresAfter == null ? null : context.now().plus(expiresAfter), true);
        }
        if (context.now().isBefore(context.waitUntil())) {
            return new StepResult.Waiting(context.waitUntil(), true);
        }
        boolean approve = "APPROVE".equals(Config.upper(context.config(), "onExpiry", "REJECT"));
        if (!approve && "FAIL".equals(Config.upper(context.config(), "rejectAction", "FAIL"))) {
            return new StepResult.Failure("Approval expired at " + context.waitUntil() + " without a decision", false);
        }
        return StepResult.Success.of(objectMapper.createObjectNode()
                .put("decision", approve ? "APPROVED" : "REJECTED")
                .put("decidedBy", "system:expiry")
                .put("decidedAt", context.now().toString()));
    }

    public static boolean failsOnReject(com.fasterxml.jackson.databind.JsonNode config) {
        return "FAIL".equals(Config.upper(config, "rejectAction", "FAIL"));
    }
}
