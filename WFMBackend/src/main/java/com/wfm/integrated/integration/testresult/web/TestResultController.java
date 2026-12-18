package com.wfm.integrated.integration.testresult.web;

import com.wfm.integrated.common.logging.RequestCorrelationFilter;
import com.wfm.integrated.integration.testresult.TestResultIntakeService;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultSubmissionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/integration/test-results")
@Tag(name = "Test Results Integration", description = "Inbound results from external test systems")
public class TestResultController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    static final String REQUEST_EXAMPLE = """
            {
              "externalResultId": "OTDR-2026-000187",
              "sourceSystem": "EXFO-TestCloud",
              "workOrderId": "6762a1f0c3b4d5e6f7a8b9c0",
              "externalOrderId": "OSM-778812",
              "taskId": "6762a1f0c3b4d5e6f7a8b9d1",
              "testType": "OTDR",
              "status": "passed",
              "measuredAt": "2026-12-17T14:32:05Z",
              "results": [
                {"name": "spliceLoss", "value": 0.12, "unit": "dB", "lowerLimit": 0, "upperLimit": 0.3, "status": "passed"},
                {"name": "fiberLength", "value": 1843.5, "unit": "m"}
              ],
              "device": {"model": "FTB-4-PRO", "manufacturer": "EXFO", "serialNumber": "SN-99812", "firmwareVersion": "3.2.1"},
              "document": {"fileName": "otdr-trace-000187.sor", "contentType": "application/octet-stream",
                           "url": "https://testcloud.example.com/reports/000187.sor", "sizeBytes": 48213},
              "attributes": {"wavelengthNm": 1550, "technicianBadge": "T-4471"}
            }
            """;

    static final String LINKED_EXAMPLE = """
            {
              "resultId": "6762b3a1d4e5f60718293a4b",
              "externalResultId": "OTDR-2026-000187",
              "sourceSystem": "EXFO-TestCloud",
              "workOrderId": "6762a1f0c3b4d5e6f7a8b9c0",
              "externalOrderId": "OSM-778812",
              "taskId": "6762a1f0c3b4d5e6f7a8b9d1",
              "linkStatus": "linked",
              "receivedAt": "2026-12-17T14:33:10.512Z",
              "correlationId": "c0ffee00-1234-4abc-9def-000000000001",
              "idempotencyKey": "exfo-000187-attempt",
              "message": "Test result accepted and linked to task"
            }
            """;

    static final String DUPLICATE_EXAMPLE = """
            {
              "resultId": "6762b3a1d4e5f60718293a4b",
              "externalResultId": "OTDR-2026-000187",
              "sourceSystem": "EXFO-TestCloud",
              "workOrderId": "6762a1f0c3b4d5e6f7a8b9c0",
              "taskId": "6762a1f0c3b4d5e6f7a8b9d1",
              "linkStatus": "duplicate",
              "receivedAt": "2026-12-17T14:33:10.512Z",
              "correlationId": "c0ffee00-1234-4abc-9def-000000000002",
              "idempotencyKey": "exfo-000187-attempt",
              "message": "Duplicate submission; original acknowledgement returned"
            }
            """;

    static final String VALIDATION_EXAMPLE = """
            {
              "type": "about:blank#validation",
              "title": "Bad Request",
              "status": 400,
              "detail": "Validation failed",
              "instance": "/integration/test-results",
              "correlationId": "c0ffee00-1234-4abc-9def-000000000003",
              "errors": ["status: must be one of: passed, failed, error", "orderReferenceProvided: workOrderId or externalOrderId is required"]
            }
            """;

    static final String CONFLICT_EXAMPLE = """
            {
              "type": "about:blank#conflict",
              "title": "Conflict",
              "status": 409,
              "detail": "Idempotency-Key 'exfo-000187-attempt' was already used for a different test result",
              "instance": "/integration/test-results",
              "correlationId": "c0ffee00-1234-4abc-9def-000000000004"
            }
            """;

    private final TestResultIntakeService intakeService;

    public TestResultController(TestResultIntakeService intakeService) {
        this.intakeService = intakeService;
    }

    @Operation(
            summary = "Submit an external test result",
            description = "Validates and acknowledges a test result. Returns 202 with linkStatus: "
                    + "linked (taskId supplied), pending_task (no taskId yet), late (measuredAt older than "
                    + "the late-arrival window), or duplicate (same sourceSystem + externalResultId already "
                    + "accepted; the original resultId is returned).",
            parameters = @Parameter(
                    in = ParameterIn.HEADER,
                    name = "X-API-Key",
                    description = "Integration API key (required when wfm.integration.ingest.api-key is set)",
                    schema = @Schema(type = "string")),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = TestResultSubmissionRequest.class),
                            examples = @ExampleObject(name = "otdr", value = REQUEST_EXAMPLE))),
            responses = {
                @ApiResponse(
                        responseCode = "202",
                        description = "Accepted",
                        content = @Content(
                                mediaType = MediaType.APPLICATION_JSON_VALUE,
                                schema = @Schema(implementation = TestResultAcknowledgement.class),
                                examples = {
                                    @ExampleObject(name = "linked", value = LINKED_EXAMPLE),
                                    @ExampleObject(name = "duplicate", value = DUPLICATE_EXAMPLE)
                                })),
                @ApiResponse(
                        responseCode = "400",
                        description = "Missing/invalid fields or malformed JSON",
                        content = @Content(
                                mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                schema = @Schema(implementation = ProblemDetail.class),
                                examples = @ExampleObject(name = "validation", value = VALIDATION_EXAMPLE))),
                @ApiResponse(responseCode = "401", description = "Missing or invalid X-API-Key"),
                @ApiResponse(
                        responseCode = "409",
                        description = "Idempotency-Key reused for a different result",
                        content = @Content(
                                mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                schema = @Schema(implementation = ProblemDetail.class),
                                examples = @ExampleObject(name = "conflict", value = CONFLICT_EXAMPLE)))
            })
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TestResultAcknowledgement submit(
            @Valid @RequestBody TestResultSubmissionRequest request,
            @Parameter(description = "Client key for safe retries; defaults to sourceSystem:externalResultId")
                    @RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false)
                    String idempotencyKey,
            @Parameter(description = "Propagated correlation id; generated when absent")
                    @RequestHeader(value = RequestCorrelationFilter.CORRELATION_ID_HEADER, required = false)
                    String correlationId) {
        String effectiveCorrelationId = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (effectiveCorrelationId == null || effectiveCorrelationId.isBlank()) {
            effectiveCorrelationId = correlationId;
        }
        return intakeService.accept(request, idempotencyKey, effectiveCorrelationId);
    }
}
