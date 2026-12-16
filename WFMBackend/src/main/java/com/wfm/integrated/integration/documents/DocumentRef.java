package com.wfm.integrated.integration.documents;

import java.util.Map;

/** Result of attaching or resolving a document via {@link DocumentStore}. */
public record DocumentRef(
        String id,
        String taskId,
        String filename,
        String documentType,
        String provider,
        String externalRef,
        String url,
        boolean nomenclatureValid,
        Map<String, Object> metadata) {}
