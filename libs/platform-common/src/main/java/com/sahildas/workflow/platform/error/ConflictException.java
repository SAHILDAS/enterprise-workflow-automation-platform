package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

public class ConflictException extends PlatformException {

    public ConflictException(String code, String detail) {
        super(HttpStatus.CONFLICT, code, "Conflict", detail);
    }
}
