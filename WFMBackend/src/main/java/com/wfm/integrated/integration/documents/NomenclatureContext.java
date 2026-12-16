package com.wfm.integrated.integration.documents;

/** Values substituted into the nomenclature pattern when validating a filename. */
public record NomenclatureContext(String workOrderId, String taskId, String docType) {}
