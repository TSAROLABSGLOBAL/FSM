package com.wfm.integrated.common.web;

import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/**
 * Builds RFC 7807 Problem Details with a consistent {@code type}, {@code instance}, and optional
 * {@code correlationId} from the request MDC.
 */
public final class ProblemDetailsSupport {

    public static final String CORRELATION_ID_PROPERTY = "correlationId";

    private ProblemDetailsSupport() {}

    public static ProblemDetail create(
            HttpStatus status, String title, String detail, String typeFragment, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("about:blank#" + typeFragment));
        if (request != null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        attachCorrelationId(problem);
        return problem;
    }

    public static void attachCorrelationId(ProblemDetail problem) {
        String correlationId = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (correlationId != null && !correlationId.isBlank()) {
            problem.setProperty(CORRELATION_ID_PROPERTY, correlationId);
        }
    }
}
