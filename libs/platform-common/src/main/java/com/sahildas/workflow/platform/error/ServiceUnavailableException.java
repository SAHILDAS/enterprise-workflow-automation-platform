package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

public class ServiceUnavailableException extends PlatformException {

    public ServiceUnavailableException(String detail) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "dependency-unavailable", "Dependency unavailable", detail);
    }
}
