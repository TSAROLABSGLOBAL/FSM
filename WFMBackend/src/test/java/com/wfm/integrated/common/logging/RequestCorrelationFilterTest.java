package com.wfm.integrated.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestCorrelationFilterTest {

  private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

  @Test
  void usesIncomingCorrelationHeader() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestCorrelationFilter.CORRELATION_ID_HEADER, "corr-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (FilterChain) (req, res) -> {
      assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isEqualTo("corr-123");
    });

    assertThat(response.getHeader(RequestCorrelationFilter.CORRELATION_ID_HEADER))
        .isEqualTo("corr-123");
    assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isNull();
  }

  @Test
  void usesRequestIdHeaderWhenCorrelationAbsent() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestCorrelationFilter.REQUEST_ID_HEADER, "req-456");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (FilterChain) (req, res) -> {
      assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isEqualTo("req-456");
    });

    assertThat(response.getHeader(RequestCorrelationFilter.CORRELATION_ID_HEADER))
        .isEqualTo("req-456");
  }

  @Test
  void generatesCorrelationIdWhenNoHeaders() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, (FilterChain) (req, res) -> {
      String correlationId = MDC.get(RequestCorrelationFilter.MDC_KEY);
      assertThat(correlationId).isNotBlank();
      assertThat(response.getHeader(RequestCorrelationFilter.CORRELATION_ID_HEADER))
          .isEqualTo(correlationId);
    });
  }
}
