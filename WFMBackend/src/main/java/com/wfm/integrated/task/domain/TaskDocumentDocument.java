package com.wfm.integrated.task.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "task_documents")
public class TaskDocumentDocument {

    @Id
    private String id;

    @Column(name = "task_id")
    private String taskId;

    private String filename;

    @Column(name = "document_type")
    private String documentType;

    @Column(name = "storage_path")
    private String storagePath;

    @Column(name = "file_size")
    private long fileSize;

    @Column(name = "uploaded_by")
    private String uploadedBy;

    private String url;

    /** Storage backend: local | sharepoint */
    private String provider = "local";

    /** External DMS / SharePoint item id or URL. */
    @Column(name = "external_ref")
    private String externalRef;

    /** Whether filename passed nomenclature validation at attach time. */
    @Column(name = "nomenclature_valid")
    private Boolean nomenclatureValid;

    @Column(name = "created_at")
    private Instant createdAt;
}
