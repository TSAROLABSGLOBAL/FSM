package com.wfm.integrated.integration.crm;

import com.wfm.integrated.config.CrmIntegrationProperties;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import com.wfm.integrated.territory.TerritoryEnrichmentService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Builds CRM callback {@code workOrder.extensions} from task output_data, documents, and
 * asset reservations. TMF {@code state} stays coarse; enrichment is additive metadata.
 */
@Service
public class CrmCallbackEnrichmentService {

    private final CrmIntegrationProperties properties;
    private final OrderRepository orderRepository;
    private final TaskInstanceRepository taskRepository;
    private final TaskDocumentRepository documentRepository;
    private final AssetReservationRepository reservationRepository;

    public CrmCallbackEnrichmentService(
            CrmIntegrationProperties properties,
            OrderRepository orderRepository,
            TaskInstanceRepository taskRepository,
            TaskDocumentRepository documentRepository,
            AssetReservationRepository reservationRepository) {
        this.properties = properties;
        this.orderRepository = orderRepository;
        this.taskRepository = taskRepository;
        this.documentRepository = documentRepository;
        this.reservationRepository = reservationRepository;
    }

    public boolean isEnabled() {
        return properties.enrichmentEnabled();
    }

    /**
     * @param operationalPhase optional wire phase for this milestone (extension only)
     */
    public Map<String, Object> buildExtensions(String workOrderId, String operationalPhase) {
        Map<String, Object> ext = new LinkedHashMap<>();
        ext.put("vendor", normalizeVendor(properties.vendor()));
        if (operationalPhase != null && !operationalPhase.isBlank()) {
            ext.put("operationalPhase", operationalPhase.trim());
        }
        if (!isEnabled() || workOrderId == null || workOrderId.isBlank()) {
            return ext;
        }

        OrderDocument order = orderRepository.findById(workOrderId).orElse(null);
        String tenant = order != null && order.getTenantId() != null ? order.getTenantId() : "default";
        TerritoryEnrichmentService.territoryFromOrder(order)
                .ifPresent(territory -> ext.put("territory", territory.toMap()));
        List<TaskInstanceDocument> tasks = taskRepository.findByOrderIdAndTenantId(workOrderId, tenant);

        List<String> summaries = new ArrayList<>();
        List<Map<String, Object>> reservationRefs = new ArrayList<>();
        List<Map<String, Object>> documentRefs = new ArrayList<>();
        Object evidenceAudit = null;
        Object manualAudit = null;
        Object inventorySync = null;
        Object closureHold = null;
        String closureCode = null;

        for (TaskInstanceDocument task : tasks) {
            if (task.getNotes() != null && !task.getNotes().isBlank()) {
                summaries.add(task.getName() != null ? task.getName() + ": " + task.getNotes() : task.getNotes());
            }
            Map<String, Object> out = task.getOutputData();
            if (out != null) {
                if (out.get("result") != null) {
                    summaries.add(String.valueOf(out.get("result")));
                }
                if (evidenceAudit == null && out.get("evidence_audit") != null) {
                    evidenceAudit = out.get("evidence_audit");
                }
                if (manualAudit == null && out.get("manual_audit") != null) {
                    manualAudit = out.get("manual_audit");
                }
                if (inventorySync == null && out.get("inventory_sync") != null) {
                    inventorySync = out.get("inventory_sync");
                }
                if (closureHold == null && out.get("closure_hold") != null) {
                    closureHold = out.get("closure_hold");
                    if (closureHold instanceof Map<?, ?> hold) {
                        Object codes = hold.get("reason_codes");
                        if (codes instanceof List<?> list && !list.isEmpty()) {
                            closureCode = String.valueOf(list.get(0));
                        }
                    }
                }
            }
            if (operationalPhase == null
                    && task.getOperationalPhase() != null
                    && !task.getOperationalPhase().isBlank()) {
                ext.putIfAbsent("operationalPhase", task.getOperationalPhase());
            }

            for (AssetReservationDocument row :
                    reservationRepository.findByTaskIdOrderByCreatedAtDesc(task.getId())) {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("id", row.getId());
                ref.put("reservationNumber", row.getReservationNumber());
                ref.put("externalResourceId", row.getExternalResourceId());
                ref.put("status", row.getStatus());
                ref.put("syncStatus", row.getSyncStatus());
                reservationRefs.add(ref);
            }

            for (TaskDocumentDocument doc :
                    documentRepository.findByTaskIdOrderByCreatedAtAsc(task.getId())) {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("id", doc.getId());
                ref.put("taskId", doc.getTaskId());
                ref.put("filename", doc.getFilename());
                ref.put("documentType", doc.getDocumentType());
                ref.put("provider", doc.getProvider());
                ref.put("externalRef", doc.getExternalRef());
                ref.put("url", doc.getUrl());
                documentRefs.add(ref);
            }
        }

        if (!summaries.isEmpty()) {
            ext.put("completionSummary", String.join(" | ", summaries));
        }
        if (closureCode != null) {
            ext.put("closureCode", closureCode);
        }
        if (closureHold != null) {
            ext.put("closureHold", closureHold);
        }
        if (evidenceAudit != null) {
            ext.put("evidenceAudit", evidenceAudit);
        }
        if (manualAudit != null) {
            ext.put("manualAudit", manualAudit);
        }
        if (inventorySync != null) {
            ext.put("inventorySync", inventorySync);
        }
        if (!reservationRefs.isEmpty()) {
            ext.put("reservationIds", reservationRefs);
        }
        if (!documentRefs.isEmpty()) {
            ext.put("documentRefs", documentRefs);
        }
        ext.put("taskCount", tasks.size());
        return ext;
    }

    private static String normalizeVendor(String vendor) {
        if (vendor == null || vendor.isBlank()) {
            return "generic";
        }
        String v = vendor.trim().toLowerCase();
        // Config alias only — same HTTP adapter, no Siebel stack.
        if ("siebel".equals(v)) {
            return "siebel";
        }
        return v;
    }
}
