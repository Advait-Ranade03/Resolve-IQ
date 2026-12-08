package com.resolveiq.exception;

import org.springframework.http.HttpStatus;

/** The request is well-formed but the current state of the data does not allow it. */
public class BusinessRuleException extends ApiException {

    public BusinessRuleException(String message) {
        super(HttpStatus.CONFLICT, "BUSINESS_RULE", message);
    }
}
