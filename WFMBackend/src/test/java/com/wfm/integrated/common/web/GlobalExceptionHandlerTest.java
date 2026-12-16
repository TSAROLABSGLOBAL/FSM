package com.wfm.integrated.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Mock
    private HttpServletRequest request;

    @BeforeEach
    void setUpMdc() {
        MDC.put(RequestCorrelationFilter.MDC_KEY, "test-corr-id");
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void validation_returns400WithErrorsAndCorrelationId() throws NoSuchMethodException {
        whenRequestUri("/auth/login");
        BeanPropertyBindingResult bindingResult =
                new BeanPropertyBindingResult(new Object(), "loginRequest");
        bindingResult.addError(new FieldError("loginRequest", "username", "must not be blank"));
        MethodParameter parameter = new MethodParameter(
                GlobalExceptionHandlerTest.class.getDeclaredMethod("sampleLogin", String.class, String.class),
                0);
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<ProblemDetail> response = handler.handleValidation(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getDetail()).isEqualTo("Validation failed");
        assertThat(response.getBody().getTitle()).isEqualTo("Bad Request");
        assertThat(response.getBody().getInstance().toString()).isEqualTo("/auth/login");
        assertThat(response.getBody().getProperties()).containsKey("errors");
        assertThat(response.getBody().getProperties().get("errors")).asList().contains("username: must not be blank");
        assertThat(response.getBody().getProperties().get(ProblemDetailsSupport.CORRELATION_ID_PROPERTY))
                .isEqualTo("test-corr-id");
    }

    @Test
    void notFound_returns404ProblemDetail() {
        whenRequestUri("/orders/x");
        ResponseEntity<ProblemDetail> response =
                handler.handleNotFound(new ResourceNotFoundException("Order not found"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getDetail()).isEqualTo("Order not found");
        assertThat(response.getBody().getTitle()).isEqualTo("Not Found");
        assertThat(response.getBody().getProperties().get(ProblemDetailsSupport.CORRELATION_ID_PROPERTY))
                .isEqualTo("test-corr-id");
    }

    @Test
    void responseStatus_returnsMatchingStatus() {
        whenRequestUri("/auth/login");
        ResponseEntity<ProblemDetail> response = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Incorrect username or password"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getDetail()).isEqualTo("Incorrect username or password");
    }

    @Test
    void businessRuleViolation_returns409() {
        whenRequestUri("/orders/ord-1");
        ResponseEntity<ProblemDetail> response = handler.handleConflict(
                new BusinessRuleViolationException("Order cannot be modified in current state"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getDetail()).contains("cannot be modified");
    }

    @Test
    void authentication_returns401WithoutLeakingDetails() {
        whenRequestUri("/orders");
        ResponseEntity<ProblemDetail> response =
                handler.handleAuth(new BadCredentialsException("bad token"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getDetail()).isEqualTo("Unauthorized");
    }

    @Test
    void accessDenied_returns401() {
        whenRequestUri("/admin");
        ResponseEntity<ProblemDetail> response = handler.handleAuth(new AccessDeniedException("denied"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void downstream4xx_returnsStatusAndSafeMessage() {
        whenRequestUri("/process/start");
        ResponseEntity<ProblemDetail> response = handler.handleDownstream(
                new DownstreamServiceException("BPMN rejected request", 422), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().getDetail()).isEqualTo("BPMN rejected request");
    }

    @Test
    void downstreamInvalidStatus_defaultsTo502() {
        whenRequestUri("/process/start");
        ResponseEntity<ProblemDetail> response = handler.handleDownstream(
                new DownstreamServiceException("Upstream unavailable", 599), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
    }

    @Test
    void downstream5xx_returnsStatus() {
        whenRequestUri("/process/start");
        ResponseEntity<ProblemDetail> response = handler.handleDownstream(
                new DownstreamServiceException("BPMN unavailable", 503), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void methodNotSupported_returns405() {
        whenRequestUri("/health", "POST");
        ResponseEntity<ProblemDetail> response = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("POST", java.util.List.of("GET")), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody().getDetail()).contains("POST");
        assertThat(response.getBody().getDetail()).contains("GET");
    }

    @Test
    void generic_returns500WithoutStackInBody() {
        whenRequestUri("/orders");
        ResponseEntity<ProblemDetail> response =
                handler.handleGeneric(new RuntimeException("database exploded"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getDetail()).isEqualTo("An unexpected error occurred");
        assertThat(response.getBody().getDetail()).doesNotContain("database");
    }

    @SuppressWarnings("unused")
    private void sampleLogin(String username, String password) {}

    private void whenRequestUri(String uri) {
        whenRequestUri(uri, "GET");
    }

    private void whenRequestUri(String uri, String method) {
        when(request.getRequestURI()).thenReturn(uri);
        when(request.getMethod()).thenReturn(method);
    }
}
