package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.WorkflowDefinitionSnapshot;
import com.sahildas.workflow.executionservice.domain.WorkflowExecution;
import com.sahildas.workflow.platform.error.InvalidStateTransitionException;
import org.springframework.stereotype.Component;

@Component
public class SnapshotReader {

    private final ObjectMapper objectMapper;

    public SnapshotReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public WorkflowDefinitionSnapshot read(WorkflowExecution execution) {
        if (execution.isLegacy()) {
            throw new InvalidStateTransitionException("legacy execution", execution.getStatus(), "run");
        }
        return objectMapper.convertValue(execution.getDefinitionSnapshot(), WorkflowDefinitionSnapshot.class);
    }

    public StepDefinition step(WorkflowExecution execution, String stepKey) {
        return read(execution).step(stepKey).orElseThrow(() -> new IllegalStateException(
                "Step '" + stepKey + "' is not in the definition of execution " + execution.getId()));
    }
}
