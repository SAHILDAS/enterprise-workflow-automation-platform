package com.sahildas.workflow.workflowservice.domain.enums;

public enum WorkflowVersionStatus {
    /** Editable. At most one per workflow. */
    DRAFT,
    /** Immutable and runnable. */
    PUBLISHED,
    /** Superseded by a newer published version; still runnable if explicitly selected. */
    DEPRECATED
}
