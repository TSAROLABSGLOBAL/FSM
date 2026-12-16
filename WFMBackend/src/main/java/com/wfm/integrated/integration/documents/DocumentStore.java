package com.wfm.integrated.integration.documents;

/**
 * Port for document storage backends (local disk, SharePoint, future DMS adapters).
 * Core FSM depends on this interface — not on SharePoint specifically.
 */
public interface DocumentStore {

    /** Attach a document reference (and optionally bytes) to a task. */
    DocumentRef attach(DocumentAttachRequest request);

    /** Resolve an existing document id or external ref to a {@link DocumentRef}. */
    DocumentRef resolve(String documentIdOrExternalRef);

    /**
     * Validate a filename against the configured nomenclature pattern for the given context.
     * Returns true when validation is disabled or the name matches.
     */
    boolean validateNomenclature(String filename, NomenclatureContext context);
}
