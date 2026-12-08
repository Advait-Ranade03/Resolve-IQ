package com.resolveiq.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Base of all expected failures. Each subclass fixes its HTTP status and machine-readable code. */
@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
}
