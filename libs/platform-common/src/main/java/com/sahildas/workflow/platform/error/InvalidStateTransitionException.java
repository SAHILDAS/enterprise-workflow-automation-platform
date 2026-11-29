package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

/**
 * Thrown by domain objects when an action is not allowed from the current state,
 * e.g. completing an execution that never started.
 */
public class InvalidStateTransitionException extends PlatformException {

    public InvalidStateTransitionException(String entity, Object currentState, String action) {
        super(HttpStatus.CONFLICT, "invalid-state-transition", "Invalid state transition",
                "Cannot " + action + " " + entity + " in state " + currentState);
    }
}
