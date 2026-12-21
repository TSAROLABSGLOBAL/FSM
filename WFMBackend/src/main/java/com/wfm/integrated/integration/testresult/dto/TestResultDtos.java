package com.wfm.integrated.integration.testresult.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Contract for external test systems submitting results via {@code POST /integration/test-results}. */
public final class TestResultDtos {

    public static final String STATUS_PATTERN = "passed|failed|error";
    public static final String STATUS_MESSAGE = "must be one of: passed, failed, error";

    private TestResultDtos() {}

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Schema(description = "Test result submitted by an external test system")
    public record TestResultSubmissionRequest(
            @Schema(description = "Unique result id in the source system", example = "OTDR-2026-000187")
                    @NotBlank
                    @Size(max = 128)
                    String externalResultId,
            @Schema(description = "Identifier of the submitting test system", example = "EXFO-TestCloud")
                    @NotBlank
                    @Size(max = 64)
                    String sourceSystem,
            @Schema(description = "WFM work order id; required when externalOrderId is absent",
                            example = "6762a1f0c3b4d5e6f7a8b9c0")
                    @Size(max = 128)
                    String workOrderId,
            @Schema(description = "Upstream (CRM/OSM) order id; required when workOrderId is absent",
                            example = "OSM-778812")
                    @Size(max = 128)
                    String externalOrderId,
            @Schema(description = "WFM task id the result belongs to; omit if not yet known",
                            example = "6762a1f0c3b4d5e6f7a8b9d1")
                    @Size(max = 128)
                    String taskId,
            @Schema(description = "Kind of test performed", example = "OTDR")
                    @NotBlank
                    @Size(max = 64)
                    String testType,
            @Schema(description = "Overall outcome", allowableValues = {"passed", "failed", "error"},
                            example = "passed")
                    @NotBlank
                    @Pattern(regexp = STATUS_PATTERN, message = STATUS_MESSAGE)
                    String status,
            @Schema(description = "When the measurement was taken (ISO-8601 with offset)",
                            example = "2026-12-17T14:32:05Z")
                    @NotNull
                    OffsetDateTime measuredAt,
            @Schema(description = "Individual measurements") @Valid @Size(max = 500) List<@NotNull @Valid TestMeasurement> results,
            @Valid TestDevice device,
            @Valid TestDocument document,
            @Schema(description = "Free-form source-specific attributes") Map<String, Object> attributes) {

        @JsonIgnore
        @Schema(hidden = true)
        @AssertTrue(message = "workOrderId or externalOrderId is required")
        public boolean isOrderReferenceProvided() {
            return hasText(workOrderId) || hasText(externalOrderId);
        }
    }

    @Schema(description = "A single measured value")
    public record TestMeasurement(
            @Schema(example = "spliceLoss") @NotBlank @Size(max = 128) String name,
            @Schema(description = "Measured value (number, string or boolean)", example = "0.12") Object value,
            @Schema(example = "dB") @Size(max = 32) String unit,
            @Schema(example = "0") BigDecimal lowerLimit,
            @Schema(example = "0.3") BigDecimal upperLimit,
            @Schema(allowableValues = {"passed", "failed", "error"}, example = "passed")
                    @Pattern(regexp = STATUS_PATTERN, message = STATUS_MESSAGE)
                    String status) {}

    @Schema(description = "Test instrument that produced the result")
    public record TestDevice(
            @Schema(example = "FTB-4-PRO") @Size(max = 128) String model,
            @Schema(example = "EXFO") @Size(max = 128) String manufacturer,
            @Schema(example = "SN-99812") @Size(max = 128) String serialNumber,
            @Schema(example = "3.2.1") @Size(max = 64) String firmwareVersion,
            @Schema(example = "2026-06-01") @Size(max = 32) String calibrationDate) {}

    @Schema(description = "Report or trace file produced by the test; provide url or contentBase64")
    public record TestDocument(
            @Schema(example = "otdr-trace-000187.sor") @NotBlank @Size(max = 255) String fileName,
            @Schema(example = "application/octet-stream") @Size(max = 128) String contentType,
            @Schema(example = "https://testcloud.example.com/reports/000187.sor") @Size(max = 2048) String url,
            @Schema(description = "Inline file content, Base64-encoded") String contentBase64,
            @Schema(example = "48213") @PositiveOrZero Long sizeBytes) {

        @JsonIgnore
        @Schema(hidden = true)
        @AssertTrue(message = "url or contentBase64 is required")
        public boolean isContentProvided() {
            return hasText(url) || hasText(contentBase64);
        }
    }

    @Schema(description = "How the result relates to WFM work at intake time")
    public enum LinkStatus {
        LINKED("linked"),
        PENDING_TASK("pending_task"),
        LATE("late"),
        DUPLICATE("duplicate");

        private final String value;

        LinkStatus(String value) {
            this.value = value;
        }

        @JsonValue
        public String value() {
            return value;
        }

        public static LinkStatus fromValue(String value) {
            for (LinkStatus status : values()) {
                if (status.value.equals(value)) {
                    return status;
                }
            }
            throw new IllegalArgumentException("Unknown link status: " + value);
        }
    }

    @Schema(description = "Acknowledgement returned with HTTP 202 Accepted")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TestResultAcknowledgement(
            @Schema(description = "WFM-assigned id for this result (stable across duplicate submissions)",
                            example = "6762b3a1d4e5f60718293a4b")
                    String resultId,
            @Schema(example = "OTDR-2026-000187") String externalResultId,
            @Schema(example = "EXFO-TestCloud") String sourceSystem,
            @Schema(example = "6762a1f0c3b4d5e6f7a8b9c0") String workOrderId,
            @Schema(example = "OSM-778812") String externalOrderId,
            @Schema(example = "6762a1f0c3b4d5e6f7a8b9d1") String taskId,
            @Schema(description = "WFM task definition of the linked task, if any", example = "fiber_acceptance_test")
                    String taskDefinitionId,
            @Schema(description = "Evidence slot on the task the result fills", example = "otdr")
                    String evidenceSlot,
            @Schema(allowableValues = {"linked", "pending_task", "late", "duplicate"}, example = "linked")
                    LinkStatus linkStatus,
            @Schema(example = "2026-12-17T14:33:10.512Z") Instant receivedAt,
            @Schema(example = "c0ffee00-1234-4abc-9def-000000000001") String correlationId,
            @Schema(example = "EXFO-TestCloud:OTDR-2026-000187") String idempotencyKey,
            @Schema(example = "Test result accepted and linked to task") String message,
            @Schema(description = "Whether the result is recorded in its task's evidence",
                            allowableValues = {"pending", "attached", "failed"}, example = "attached")
                    String evidenceStatus) {}

    @Schema(description = "A stored test result; document content is never returned, only its metadata")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TestResultResponse(
            @Schema(example = "6762b3a1d4e5f60718293a4b") String resultId,
            @Schema(example = "OTDR-2026-000187") String externalResultId,
            @Schema(example = "EXFO-TestCloud") String sourceSystem,
            @Schema(example = "6762a1f0c3b4d5e6f7a8b9c0") String workOrderId,
            @Schema(example = "OSM-778812") String externalOrderId,
            @Schema(example = "6762a1f0c3b4d5e6f7a8b9d1") String taskId,
            @Schema(example = "OTDR") String testType,
            @Schema(example = "fiber_acceptance_test") String taskDefinitionId,
            @Schema(example = "otdr") String evidenceSlot,
            @Schema(allowableValues = {"passed", "failed", "error"}, example = "passed") String status,
            @Schema(allowableValues = {"linked", "pending_task", "late"}, example = "linked") LinkStatus linkStatus,
            @Schema(example = "2026-12-17T14:32:05Z") Instant measuredAt,
            @Schema(example = "2026-12-17T14:33:10.512Z") Instant receivedAt,
            @Schema(example = "exfo-000187-attempt") String idempotencyKey,
            @Schema(example = "c0ffee00-1234-4abc-9def-000000000001") String correlationId,
            List<TestMeasurement> results,
            TestDevice device,
            TestDocument document,
            Map<String, Object> attributes,
            @Schema(description = "Whether the result is recorded in its task's evidence",
                            allowableValues = {"pending", "attached", "failed"}, example = "attached")
                    String evidenceStatus,
            @Schema(description = "Outcome for the report document",
                            allowableValues = {"none", "attached", "reused", "rejected", "failed"},
                            example = "attached")
                    String documentStatus,
            @Schema(description = "Id of the stored report document", example = "3f6c1c1e-8a52-4a43-9a0e-5f1f1d2c8b10")
                    String documentId,
            @Schema(description = "Processing and audit history; only returned when fetching a single result")
                    List<TestResultEvent> history) {}

    @Schema(description = "A processing or audit event recorded for a test result")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TestResultEvent(
            @Schema(allowableValues = {"received", "duplicate_received", "task_attached", "document_attached",
                            "document_reused", "document_rejected", "evidence_updated", "evidence_attach_failed"},
                            example = "received")
                    String eventType,
            @Schema(example = "linked") LinkStatus linkStatus,
            @Schema(example = "exfo-000187-attempt") String idempotencyKey,
            @Schema(example = "c0ffee00-1234-4abc-9def-000000000001") String correlationId,
            @Schema(example = "Test result accepted and linked to task") String message,
            Map<String, Object> details,
            @Schema(example = "2026-12-17T14:33:10.512Z") Instant createdAt) {}
}
