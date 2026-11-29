package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.executionservice.engine.ConditionEvaluator;
import com.sahildas.workflow.executionservice.engine.StepContext;
import com.sahildas.workflow.executionservice.engine.StepHandler;
import com.sahildas.workflow.executionservice.engine.StepResult;
import org.springframework.stereotype.Component;

import java.util.List;

/** Takes the first branch whose expression is true; otherwise continues at {@code next} (the "else"). */
@Component
public class ConditionStepHandler implements StepHandler {

    private final ConditionEvaluator evaluator;
    private final ObjectMapper objectMapper;

    public ConditionStepHandler(ConditionEvaluator evaluator, ObjectMapper objectMapper) {
        this.evaluator = evaluator;
        this.objectMapper = objectMapper;
    }

    @Override
    public StepType type() {
        return StepType.CONDITION;
    }

    @Override
    public StepResult execute(StepContext context) {
        List<Branch> branches = context.step().branches();
        for (int i = 0; i < branches.size(); i++) {
            Branch branch = branches.get(i);
            if (evaluator.evaluate(branch.when(), context.runContext())) {
                return StepResult.Success.routeTo(objectMapper.createObjectNode()
                        .put("matchedBranch", i).put("when", branch.when()).put("next", branch.next()), branch.next());
            }
        }
        String fallback = context.step().next();
        return StepResult.Success.routeTo(objectMapper.createObjectNode()
                .put("matchedBranch", -1).put("next", fallback), fallback);
    }
}
