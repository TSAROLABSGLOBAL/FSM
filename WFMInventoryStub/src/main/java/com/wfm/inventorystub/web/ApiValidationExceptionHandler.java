package com.wfm.inventorystub.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns bean-validation failures on request bodies into a 400 that names the offending fields,
 * matching the shape of Spring Boot's default error body plus a {@code fieldErrors} list.
 * Status-carrying failures (404 / 409) keep Spring Boot's default handling.
 */
@RestControllerAdvice
public class ApiValidationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> onInvalidBody(MethodArgumentNotValidException ex,
                                                             HttpServletRequest request) {
        List<Map<String, String>> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::describe)
                .toList();
        String message = fieldErrors.stream()
                .map(e -> e.get("field") + ": " + e.get("message"))
                .reduce((a, b) -> a + "; " + b)
                .orElse("Request body validation failed");
        return ResponseEntity.badRequest().body(body(request, message, fieldErrors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> onConstraintViolation(ConstraintViolationException ex,
                                                                    HttpServletRequest request) {
        return ResponseEntity.badRequest().body(body(request, ex.getMessage(), List.of()));
    }

    private Map<String, String> describe(FieldError error) {
        Map<String, String> described = new LinkedHashMap<>();
        described.put("field", error.getField());
        described.put("message", error.getDefaultMessage() != null
                ? error.getDefaultMessage()
                : "is invalid");
        return described;
    }

    private Map<String, Object> body(HttpServletRequest request, String message,
                                     List<Map<String, String>> fieldErrors) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", OffsetDateTime.now().toString());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", HttpStatus.BAD_REQUEST.getReasonPhrase());
        body.put("message", message);
        body.put("path", request.getRequestURI());
        if (!fieldErrors.isEmpty()) {
            body.put("fieldErrors", fieldErrors);
        }
        return body;
    }
}
