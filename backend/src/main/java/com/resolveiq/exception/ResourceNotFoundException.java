package com.resolveiq.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static ResourceNotFoundException of(String type, Object id) {
        return new ResourceNotFoundException("%s %s was not found".formatted(type, id));
    }
}
