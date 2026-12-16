package com.wfm.integrated.integration.documents;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.DocumentIntegrationProperties;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import com.wfm.integrated.integration.planning.PlanningWorkflowAdvanceService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attaches planning documents via {@link DocumentStore}, enforces nomenclature, and records the
 * validated ref on {@code output_data.planning}.
 */
@Service
public class PlanningDocumentService {

    private static final Logger log = LoggerFactory.getLogger(PlanningDocumentService.class);

    public static final String PLANNING_DOC_TYPE = "planning";

    private final DocumentStore documentStore;
    private final DocumentIntegrationProperties properties;
    private final TaskInstanceRepository taskRepository;
    private final TaskDocumentRepository documentRepository;
    private final PlanningWorkflowAdvanceService planningWorkflowAdvanceService;

    public PlanningDocumentService(
            DocumentStore documentStore,
            DocumentIntegrationProperties properties,
            TaskInstanceRepository taskRepository,
            TaskDocumentRepository documentRepository,
            org.springframework.beans.factory.ObjectProvider<PlanningWorkflowAdvanceService>
                    planningWorkflowAdvanceService) {
        this.documentStore = documentStore;
        this.properties = properties;
        this.taskRepository = taskRepository;
        this.documentRepository = documentRepository;
        this.planningWorkflowAdvanceService = planningWorkflowAdvanceService.getIfAvailable();
    }

    /**
     * Attach a planning document reference. Invalid nomenclature rejects the attach and leaves the
     * task in {@code planning_pending} (or sets {@code exception} when already past planning).
     */
    @Transactional
    public Map<String, Object> attachPlanningDocument(
            String taskId,
            String tenantId,
            String filename,
            String externalRef,
            String docType,
            String uploadedBy) {
        TaskInstanceDocument task = findTask(taskId, tenantId);
        String workOrderId = task.getOrderId() != null ? task.getOrderId() : "";
        String type =
                docType != null && !docType.isBlank() ? docType.trim() : PLANNING_DOC_TYPE;

        NomenclatureContext ctx = new NomenclatureContext(workOrderId, task.getId(), type);
        boolean valid = documentStore.validateNomenclature(filename, ctx);
        if (!valid) {
            log.warn(
                    "Planning doc nomenclature rejected for task {} filename={} pattern={}",
                    taskId,
                    filename,
                    properties.nomenclature() != null
                            ? properties.nomenclature().pattern()
                            : null);
            // Stay in planning_pending when waiting on plan docs; otherwise mark exception.
            String phase = task.getOperationalPhase();
            if (phase == null
                    || phase.isBlank()
                    || OperationalPhase.PLANNING_PENDING.wireValue().equals(phase)) {
                task.setOperationalPhase(OperationalPhase.PLANNING_PENDING.wireValue());
            } else {
                task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
                task.setErrorMessage("Invalid planning document nomenclature: " + filename);
            }
            task.setUpdatedAt(Instant.now());
            taskRepository.save(task);
            throw new BusinessRuleViolationException(
                    "Invalid planning document name '%s'; expected pattern '%s'"
                            .formatted(
                                    filename,
                                    properties.nomenclature() != null
                                            ? properties.nomenclature().pattern()
                                            : DocumentNomenclatureValidator.DEFAULT_PATTERN));
        }

        byte[] content = readLocalSourceBytes(externalRef);
        DocumentRef ref =
                documentStore.attach(
                        new DocumentAttachRequest(
                                task.getId(),
                                workOrderId,
                                tenantId,
                                filename,
                                type,
                                externalRef,
                                uploadedBy != null ? uploadedBy : "system",
                                content,
                                Map.of("category", "planning")));

        // Ensure document_type is planning even if attach used planningRef
        Map<String, Object> output =
                task.getOutputData() != null
                        ? new HashMap<>(task.getOutputData())
                        : new HashMap<>();
        @SuppressWarnings("unchecked")
        Map<String, Object> planning =
                output.get("planning") instanceof Map<?, ?> m
                        ? new LinkedHashMap<>((Map<String, Object>) m)
                        : new LinkedHashMap<>();
        planning.put("documentId", ref.id());
        planning.put("documentFilename", ref.filename());
        planning.put("documentUrl", ref.url());
        planning.put("documentProvider", ref.provider());
        planning.put("documentExternalRef", ref.externalRef());
        planning.put("nomenclatureValid", true);
        planning.put("attachedAt", Instant.now().toString());
        output.put("planning", planning);
        task.setOutputData(output);
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("document", toMap(ref));
        body.put("operational_phase", task.getOperationalPhase());
        body.put("planning", planning);

        if (planningWorkflowAdvanceService != null
                && filenameEndsWithApproved(filename)
                && OperationalPhase.PLANNING_PENDING.wireValue().equals(task.getOperationalPhase())) {
            var advanced =
                    planningWorkflowAdvanceService.advanceAfterApprovedDocument(
                            task.getId(), tenantId, filename, ref.externalRef());
            if (advanced != null) {
                body.put("workflowAdvanced", true);
                body.put("taskStatus", advanced.status());
                body.put("operational_phase", advanced.operationalPhase());
            }
        }

        return body;
    }

    /**
     * Lists planning documents for a task. Only filenames whose stem ends with {@code _approved}
     * are returned (nomenclature convention for app-visible planning packs).
     */
    public List<Map<String, Object>> listPlanningDocuments(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            return List.of();
        }
        if (taskRepository.findById(taskId).isEmpty()) {
            return List.of();
        }
        return documentRepository.findByTaskIdOrderByCreatedAtAsc(taskId).stream()
                .filter(
                        d ->
                                PLANNING_DOC_TYPE.equalsIgnoreCase(d.getDocumentType())
                                        || (d.getExternalRef() != null
                                                && !d.getExternalRef().isBlank()
                                                && "sharepoint"
                                                        .equalsIgnoreCase(d.getProvider())))
                .filter(d -> filenameEndsWithApproved(d.getFilename()))
                .map(PlanningDocumentService::toDocMap)
                .toList();
    }

    /** Stem must end with {@code _approved} (e.g. {@code ..._planning_v1_approved.pdf}). */
    public static boolean filenameEndsWithApproved(String filename) {
        if (filename == null || filename.isBlank()) {
            return false;
        }
        String base = filename;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        int dot = base.lastIndexOf('.');
        String stem = dot > 0 ? base.substring(0, dot) : base;
        return stem.toLowerCase().endsWith("_approved");
    }

    /**
     * When {@code externalRef} is a path under the configured SharePoint/local folder (or an
     * absolute file that exists), load bytes so the document store can persist them locally.
     */
    private byte[] readLocalSourceBytes(String externalRef) {
        if (externalRef == null || externalRef.isBlank()) {
            return null;
        }
        // Skip http(s) refs — metadata-only attach
        String lower = externalRef.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return null;
        }
        Path root = null;
        if (properties.sharepoint() != null
                && properties.sharepoint().localPath() != null
                && !properties.sharepoint().localPath().isBlank()) {
            root = Path.of(properties.sharepoint().localPath()).toAbsolutePath().normalize();
        } else if (properties.localPath() != null && !properties.localPath().isBlank()) {
            root = Path.of(properties.localPath()).toAbsolutePath().normalize();
        }
        Path source = Path.of(externalRef);
        if (!source.isAbsolute() && root != null) {
            source = root.resolve(externalRef).normalize();
        }
        if (!Files.isRegularFile(source)) {
            return null;
        }
        try {
            return Files.readAllBytes(source);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read planning source file: " + source, ex);
        }
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    private static Map<String, Object> toMap(DocumentRef ref) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", ref.id());
        m.put("task_id", ref.taskId());
        m.put("filename", ref.filename());
        m.put("document_type", ref.documentType());
        m.put("provider", ref.provider());
        m.put("external_ref", ref.externalRef());
        m.put("url", ref.url());
        m.put("nomenclature_valid", ref.nomenclatureValid());
        return m;
    }

    private static Map<String, Object> toDocMap(TaskDocumentDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("task_id", d.getTaskId());
        m.put("filename", d.getFilename());
        m.put("document_type", d.getDocumentType());
        m.put("provider", d.getProvider());
        m.put("external_ref", d.getExternalRef());
        m.put("url", d.getUrl());
        m.put("nomenclature_valid", d.getNomenclatureValid());
        m.put("created_at", d.getCreatedAt());
        return m;
    }
}
