package com.wfm.integrated.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;

class ProblemDetailsSupportTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void create_setsTypeInstanceAndCorrelationId() {
        MDC.put(RequestCorrelationFilter.MDC_KEY, "corr-abc");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/1");

        ProblemDetail problem =
                ProblemDetailsSupport.create(HttpStatus.NOT_FOUND, "Not Found", "missing", "not-found", request);

        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(problem.getTitle()).isEqualTo("Not Found");
        assertThat(problem.getDetail()).isEqualTo("missing");
        assertThat(problem.getType().toString()).isEqualTo("about:blank#not-found");
        assertThat(problem.getInstance().toString()).isEqualTo("/orders/1");
        assertThat(problem.getProperties().get(ProblemDetailsSupport.CORRELATION_ID_PROPERTY))
                .isEqualTo("corr-abc");
    }

    @Test
    void attachCorrelationId_omitsPropertyWhenMdcEmpty() {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);

        ProblemDetailsSupport.attachCorrelationId(problem);

        assertThat(problem.getProperties()).isNullOrEmpty();
    }
}
