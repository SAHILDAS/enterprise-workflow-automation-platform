package com.sahildas.workflow.platform.error;

import org.springframework.http.HttpStatus;

public class NotFoundException extends PlatformException {

    public NotFoundException(String resource, Object id) {
        super(HttpStatus.NOT_FOUND, resource.toLowerCase().replace(' ', '-') + "-not-found",
                resource + " not found", resource + " not found: " + id);
    }
}
