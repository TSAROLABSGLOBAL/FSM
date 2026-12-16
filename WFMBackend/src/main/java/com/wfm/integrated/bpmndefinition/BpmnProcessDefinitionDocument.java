package com.wfm.integrated.bpmndefinition;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "bpmn_process_definitions")
public class BpmnProcessDefinitionDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    @Column(name = "name")
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "process_key")
    private String processKey;

    @Column(name = "bpmn_xml", columnDefinition = "TEXT")
    private String bpmnXml;

    @Column(name = "version")
    private String version = "1.0";

    @Column(name = "category")
    private String category;

    @Column(name = "tags")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> tags;

    @Column(name = "status")
    private String status = "draft";

    @Column(name = "parsed_tasks")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> parsedTasks;

    @Column(name = "metadata")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> metadata;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
