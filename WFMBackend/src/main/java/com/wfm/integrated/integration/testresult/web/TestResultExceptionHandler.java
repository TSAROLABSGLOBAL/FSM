package com.wfm.integrated.integration.testresult.web;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.wfm.integrated.common.web.ProblemDetailsSupport;
import jakarta.servlet.http.HttpServletRequest;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps unreadable request bodies to 400 for the test-results contract. Must run before
 * {@code GlobalExceptionHandler}, whose catch-all would otherwise answer 500.
 */
@RestControllerAdvice(assignableTypes = TestResultController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TestResultExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(TestResultExceptionHandler.class);

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        String detail = describe(ex);
        log.warn("Unreadable request on {} {}: {}", request.getMethod(), request.getRequestURI(), detail);
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.BAD_REQUEST, "Bad Request", detail, "malformed-request", request);
        return ResponseEntity.badRequest().body(problem);
    }

    private static String describe(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            String field = mismatch.getPath().stream()
                    .map(ref -> ref.getFieldName() != null ? ref.getFieldName() : "[" + ref.getIndex() + "]")
                    .collect(Collectors.joining("."))
                    .replace(".[", "[");
            String expected = mismatch instanceof InvalidFormatException invalid
                            && invalid.getTargetType() != null
                    ? " (expected " + invalid.getTargetType().getSimpleName() + ")"
                    : "";
            return "Invalid value for field '%s'%s".formatted(field, expected);
        }
        return "Request body is missing or is not valid JSON";
    }
}
