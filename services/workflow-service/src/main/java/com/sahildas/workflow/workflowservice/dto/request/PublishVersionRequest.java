package com.sahildas.workflow.workflowservice.dto.request;

/**
 * @param activate also make this the active version (and activate the workflow)
 */
public record PublishVersionRequest(Boolean activate) {

    public boolean shouldActivate() {
        return Boolean.TRUE.equals(activate);
    }
}
