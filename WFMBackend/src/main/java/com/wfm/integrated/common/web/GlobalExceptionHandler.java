package com.wfm.integrated.common.web;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<String> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .toList();
        log.warn(
                "Validation failed on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                errors);
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.BAD_REQUEST, "Bad Request", "Validation failed", "validation", request);
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(
            ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String detail = ex.getReason() != null ? ex.getReason() : status.getReasonPhrase();
        logClientError(status, request, detail);
        ProblemDetail problem = ProblemDetailsSupport.create(
                status, status.toString(), detail, "response-status", request);
        return ResponseEntity.status(status).body(problem);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(
            ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn("Resource not found on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.NOT_FOUND, "Not Found", ex.getMessage(), "not-found", request);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ProblemDetail> handleConflict(
            BusinessRuleViolationException ex, HttpServletRequest request) {
        log.warn("Business rule violation on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.CONFLICT, "Conflict", ex.getMessage(), "conflict", request);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler({AuthenticationException.class, AccessDeniedException.class})
    public ResponseEntity<ProblemDetail> handleAuth(Exception ex, HttpServletRequest request) {
        log.debug(
                "Unauthorized on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                ex.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.UNAUTHORIZED, "Unauthorized", "Unauthorized", "unauthorized", request);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        log.error(
                "Database constraint violation on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                ex.getMostSpecificCause().getMessage());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.CONFLICT,
                "Database Constraint Violation",
                "A database constraint was violated. Check server logs for details.",
                "database-constraint",
                request);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ProblemDetail> handleDataAccess(DataAccessException ex, HttpServletRequest request) {
        log.error(
                "Database error on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                ex.getMessage());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Database Unavailable",
                "Cannot reach PostgreSQL. Start Postgres: ./scripts/dev-up-postgres.sh",
                "database",
                request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        String supported =
                ex.getSupportedHttpMethods() != null ? ex.getSupportedHttpMethods().toString() : "unknown";
        String detail = "Request method '%s' is not supported. Supported: %s"
                .formatted(ex.getMethod(), supported);
        log.warn(
                "Method not allowed on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                detail);
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed", detail, "method-not-allowed", request);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(problem);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleUploadTooLarge(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        long maxBytes = ex.getMaxUploadSize();
        String detail = maxBytes > 0
                ? "Uploaded file is too large. Maximum allowed size is %s.".formatted(formatBytes(maxBytes))
                : "Uploaded file is too large.";
        log.warn("Upload rejected on {} {}: {}", request.getMethod(), request.getRequestURI(), detail);
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.PAYLOAD_TOO_LARGE, "Payload Too Large", detail, "upload-too-large", request);
        if (maxBytes > 0) {
            problem.setProperty("maxUploadSizeBytes", maxBytes);
        }
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(problem);
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ProblemDetail> handleMultipart(MultipartException ex, HttpServletRequest request) {
        log.warn(
                "Malformed multipart upload on {} {}: {}",
                request.getMethod(),
                request.getRequestURI(),
                ex.getMessage());
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "The upload could not be read. Retry the upload.",
                "multipart",
                request);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(DownstreamServiceException.class)
    public ResponseEntity<ProblemDetail> handleDownstream(
            DownstreamServiceException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode());
        if (status == null) {
            status = HttpStatus.BAD_GATEWAY;
        }
        if (status.is5xxServerError()) {
            log.error(
                    "Downstream service error on {} {} (status={}): {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    status.value(),
                    ex.getMessage());
        } else {
            log.warn(
                    "Downstream service error on {} {} (status={}): {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    status.value(),
                    ex.getMessage());
        }
        ProblemDetail problem = ProblemDetailsSupport.create(
                status, "Downstream service error", ex.getMessage(), "downstream", request);
        return ResponseEntity.status(status).body(problem);
    }

    /**
     * When a nested {@code @Transactional} marks rollback-only and a business rule exception is
     * overridden by Spring's commit failure, surface the original business error to the client.
     */
    @ExceptionHandler(UnexpectedRollbackException.class)
    public ResponseEntity<ProblemDetail> handleUnexpectedRollback(
            UnexpectedRollbackException ex, HttpServletRequest request) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof BusinessRuleViolationException brv) {
                return handleConflict(brv, request);
            }
        }
        return handleGeneric(ex, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGeneric(Exception ex, HttpServletRequest request) {
        log.error(
                "Unhandled exception on {} {} [correlationId={}]",
                request.getMethod(),
                request.getRequestURI(),
                MDC.get(RequestCorrelationFilter.MDC_KEY),
                ex);
        ProblemDetail problem = ProblemDetailsSupport.create(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                "An unexpected error occurred",
                "internal",
                request);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024 * 1024) {
            return "%d MB".formatted(bytes / (1024 * 1024));
        }
        if (bytes >= 1024) {
            return "%d KB".formatted(bytes / 1024);
        }
        return "%d bytes".formatted(bytes);
    }

    private static void logClientError(HttpStatus status, HttpServletRequest request, String detail) {
        if (status.is4xxClientError()) {
            log.warn(
                    "Client error {} on {} {}: {}",
                    status.value(),
                    request.getMethod(),
                    request.getRequestURI(),
                    detail);
        } else {
            log.error(
                    "Server error {} on {} {}: {}",
                    status.value(),
                    request.getMethod(),
                    request.getRequestURI(),
                    detail);
        }
    }
}
