package com.wfm.integrated.integration.planning;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.config.DocumentIntegrationProperties;
import com.wfm.integrated.config.PlanningIntegrationProperties;
import com.wfm.integrated.integration.documents.PlanningDocumentService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers {@code _approved} planning files from SharePoint (webhook or local-folder poll) and
 * advances the planning workflow when auto-advance is enabled.
 */
@Service
public class SharePointPlanningIngestService {

    private static final Logger log = LoggerFactory.getLogger(SharePointPlanningIngestService.class);

    private final PlanningIntegrationProperties planningProperties;
    private final DocumentIntegrationProperties documentProperties;
    private final TaskInstanceRepository taskRepository;
    private final PlanningDocumentService planningDocumentService;

    public SharePointPlanningIngestService(
            PlanningIntegrationProperties planningProperties,
            DocumentIntegrationProperties documentProperties,
            TaskInstanceRepository taskRepository,
            PlanningDocumentService planningDocumentService) {
        this.planningProperties = planningProperties;
        this.documentProperties = documentProperties;
        this.taskRepository = taskRepository;
        this.planningDocumentService = planningDocumentService;
    }

    @Transactional
    public Map<String, Object> ingestUploadedDocument(
            String taskId, String tenantId, String filename, String externalRef) {
        if (taskId == null || taskId.isBlank()) {
            throw new BusinessRuleViolationException("taskId is required");
        }
        if (filename == null || filename.isBlank()) {
            throw new BusinessRuleViolationException("filename is required");
        }
        if (!PlanningDocumentService.filenameEndsWithApproved(filename)) {
            throw new BusinessRuleViolationException(
                    "Planning ingest requires filename ending with _approved: " + filename);
        }
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        TaskInstanceDocument task =
                taskRepository
                        .findById(taskId)
                        .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                        .orElseThrow(
                                () ->
                                        new BusinessRuleViolationException(
                                                "Task not found: " + taskId));
        // Idempotent: attach / plan-ready / prior webhook may already have advanced the gate
        if (!OperationalPhase.PLANNING_PENDING.wireValue().equals(task.getOperationalPhase())) {
            String status = task.getStatus() != null ? task.getStatus().trim().toLowerCase(Locale.ROOT) : "";
            boolean alreadyDone =
                    "completed".equals(status)
                            || "closed".equals(status)
                            || OperationalPhase.ASSET_RESERVATION_PENDING
                                    .wireValue()
                                    .equals(task.getOperationalPhase());
            if (alreadyDone) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("source", "sharepoint-webhook");
                body.put("alreadyAdvanced", true);
                body.put("workflowAdvanced", true);
                body.put("taskId", taskId);
                body.put("taskStatus", task.getStatus());
                body.put("operational_phase", task.getOperationalPhase());
                body.put(
                        "message",
                        "Planning already advanced for this task — attach/_approved was applied earlier");
                return body;
            }
            throw new BusinessRuleViolationException(
                    "Task "
                            + taskId
                            + " is not in planning_pending (phase="
                            + task.getOperationalPhase()
                            + ")");
        }
        String ref = externalRef != null && !externalRef.isBlank() ? externalRef : filename;
        Map<String, Object> result =
                planningDocumentService.attachPlanningDocument(
                        taskId, tenant, filename, ref, PlanningDocumentService.PLANNING_DOC_TYPE, "sharepoint");
        Map<String, Object> body = new LinkedHashMap<>(result);
        body.put("source", "sharepoint-webhook");
        return body;
    }

    /** Poll local SharePoint stand-in folder for new {@code _approved} files on planning tasks. */
    public int pollLocalSharePointFolder() {
        if (!planningProperties.sharepointIngestEnabled()) {
            return 0;
        }
        Path root = resolveSharePointRoot();
        if (root == null || !Files.isDirectory(root)) {
            return 0;
        }
        List<TaskInstanceDocument> waiting =
                taskRepository.findByTenantIdAndOperationalPhase(
                        "default", OperationalPhase.PLANNING_PENDING.wireValue());
        int ingested = 0;
        for (TaskInstanceDocument task : waiting) {
            if (task.getId() == null || task.getOrderId() == null) {
                continue;
            }
            String prefix =
                    (task.getOrderId() + "_" + task.getId() + "_").toLowerCase(Locale.ROOT);
            try (Stream<Path> files = Files.list(root)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String name = file.getFileName().toString();
                    if (!name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        continue;
                    }
                    if (!PlanningDocumentService.filenameEndsWithApproved(name)) {
                        continue;
                    }
                    try {
                        ingestUploadedDocument(
                                task.getId(),
                                task.getTenantId() != null ? task.getTenantId() : "default",
                                name,
                                file.toString());
                        ingested++;
                        log.info(
                                "SharePoint poll ingested {} for task {}",
                                name,
                                task.getId());
                    } catch (Exception ex) {
                        log.debug(
                                "SharePoint poll skipped {} for task {}: {}",
                                name,
                                task.getId(),
                                ex.getMessage());
                    }
                }
            } catch (IOException ex) {
                log.warn("SharePoint poll failed for {}: {}", root, ex.getMessage());
            }
        }
        return ingested;
    }

    private Path resolveSharePointRoot() {
        if (documentProperties.sharepoint() != null
                && documentProperties.sharepoint().localPath() != null
                && !documentProperties.sharepoint().localPath().isBlank()) {
            return Path.of(documentProperties.sharepoint().localPath()).toAbsolutePath().normalize();
        }
        return null;
    }
}
