package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

public class PreconditionFailedException extends PlatformException {

    public PreconditionFailedException(String detail) {
        super(HttpStatus.PRECONDITION_FAILED, "precondition-failed", "Precondition failed", detail);
    }
}
