package com.wfm.integrated.integration.documents;

import java.util.Map;

/** Request to attach a planning (or other) document to a task. */
public record DocumentAttachRequest(
        String taskId,
        String workOrderId,
        String tenantId,
        String filename,
        String documentType,
        String externalRef,
        String uploadedBy,
        byte[] content,
        Map<String, Object> metadata) {

    public static DocumentAttachRequest planningRef(
            String taskId,
            String workOrderId,
            String tenantId,
            String filename,
            String externalRef,
            String uploadedBy) {
        return new DocumentAttachRequest(
                taskId,
                workOrderId,
                tenantId,
                filename,
                "planning",
                externalRef,
                uploadedBy,
                null,
                Map.of("category", "planning"));
    }
}
