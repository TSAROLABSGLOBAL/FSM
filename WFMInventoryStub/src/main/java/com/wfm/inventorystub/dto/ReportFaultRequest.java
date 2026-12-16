package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Body for {@code POST /resource/{id}/reportFault} — raises a fault against an in-service device.
 */
public record ReportFaultRequest(
        @NotBlank(message = "faultCode is required")
        @Size(max = 64)
        @JsonAlias({"code", "alarmCode"})
        String faultCode,

        /** CRITICAL | MAJOR | MINOR | WARNING. Defaults to MAJOR when omitted. */
        @JsonAlias({"faultSeverity", "alarmSeverity"})
        String severity,

        @Size(max = 1024)
        @JsonAlias({"faultDescription", "symptom"})
        String description,

        /** Why the device is faulty. Defaults to {@code description} when omitted. */
        @Size(max = 1024)
        @JsonAlias("reason")
        String faultReason,

        /** Technician / NMS / dispatcher that raised the fault. */
        @Size(max = 128)
        @JsonAlias({"raisedBy", "actor"})
        String reportedBy,

        /** External trouble ticket reference. */
        @Size(max = 128)
        @JsonAlias({"troubleTicketId", "faultTicketId"})
        String ticketId,

        @Size(max = 128)
        @JsonAlias({"orderId", "relatedOrderId", "faultWorkOrderId"})
        String workOrderId,

        @Size(max = 128)
        @JsonAlias("faultTaskId")
        String taskId,

        /** Idempotency key for this report. A repeat with the same id is still a new episode only when the prior fault was cleared. */
        @Size(max = 128)
        String faultReportId,

        @Size(max = 20)
        List<@NotBlank @Size(max = 128) String> faultEvidenceRefs,

        @Size(max = 1024)
        String notes) {
}
