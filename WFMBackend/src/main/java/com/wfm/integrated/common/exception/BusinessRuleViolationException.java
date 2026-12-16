package com.wfm.integrated.common.exception;

/**
 * Domain rule violation (e.g. conflicting state). Mapped to HTTP 409 by {@link
 * com.wfm.integrated.common.web.GlobalExceptionHandler}.
 */
public class BusinessRuleViolationException extends RuntimeException {

    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
