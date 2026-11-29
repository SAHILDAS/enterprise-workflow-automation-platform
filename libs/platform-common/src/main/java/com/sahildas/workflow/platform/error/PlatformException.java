package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

/**
 * Base class for errors that map to a specific HTTP problem response.
 * {@link #code()} is a stable, machine-readable identifier clients can switch on.
 */
public abstract class PlatformException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String title;

    protected PlatformException(HttpStatus status, String code, String title, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }
}
