package com.wfm.integrated.integration.tmf697;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.crm.CrmStatusSyncService;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmWorkOrderLinkRepository;
import com.wfm.integrated.integration.ingestion.OrderIngestionOrchestrator;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.CancelWorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderRef;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

@Service
public class Tmf697WorkOrderService {

    private static final String SOURCE = "TMF697";

    private final OrderIngestionOrchestrator orchestrator;
    private final Tmf697WorkOrderMapper mapper;
    private final OrderRepository orderRepository;
    private final CrmWorkOrderLinkRepository linkRepository;
    private final CrmStatusSyncService crmStatusSyncService;
    private final ObjectMapper objectMapper;
    private final Map<String, CancelWorkOrder> cancelOrders = new ConcurrentHashMap<>();

    public Tmf697WorkOrderService(
            OrderIngestionOrchestrator orchestrator,
            Tmf697WorkOrderMapper mapper,
            OrderRepository orderRepository,
            CrmWorkOrderLinkRepository linkRepository,
            CrmStatusSyncService crmStatusSyncService,
            ObjectMapper objectMapper) {
        this.orchestrator = orchestrator;
        this.mapper = mapper;
        this.orderRepository = orderRepository;
        this.linkRepository = linkRepository;
        this.crmStatusSyncService = crmStatusSyncService;
        this.objectMapper = objectMapper;
    }

    public WorkOrder create(WorkOrder request, String tenantId, boolean autoAssign, String correlationId) {
        validateCreate(request);
        String externalId = request.externalId();

        Optional<CrmWorkOrderLinkDocument> existingLink = linkRepository.findByTmfExternalId(externalId);
        if (existingLink.isPresent()) {
            OrderDocument existing = orderRepository.findById(existingLink.get().getWorkOrderId()).orElseThrow();
            return mapper.toWorkOrder(existing);
        }

        String canonicalJson = mapper.toCanonicalJson(request);
        Map<String, Object> result =
                orchestrator.processIncomingOrder(canonicalJson, "JSON", SOURCE, tenantId, autoAssign);
        String workOrderId = String.valueOf(result.get("order_id"));

        OrderDocument order =
                orderRepository
                        .findById(workOrderId)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found after create"));

        persistLink(null, externalId, workOrderId);
        crmStatusSyncService.onWorkOrderCreated(workOrderId, externalId, null, correlationId);
        notifyInProgressIfNeeded(workOrderId, String.valueOf(result.get("status")), correlationId);

        return enrich(mapper.toWorkOrder(order), request);
    }

    public WorkOrder createFromCrm(
            String crmOrderId,
            WorkOrder request,
            String tenantId,
            boolean autoAssign,
            String correlationId) {
        validateCreate(request);
        String externalId = request.externalId() != null ? request.externalId() : crmOrderId;

        Optional<CrmWorkOrderLinkDocument> existingByCrm = linkRepository.findByCrmOrderId(crmOrderId);
        if (existingByCrm.isPresent()) {
            OrderDocument existing = orderRepository.findById(existingByCrm.get().getWorkOrderId()).orElseThrow();
            return mapper.toWorkOrder(existing);
        }

        WorkOrder normalized =
                new WorkOrder(
                        request.id(),
                        request.href(),
                        request.description(),
                        externalId,
                        request.priority(),
                        request.state(),
                        request.requestedCompletionDate(),
                        request.workOrderItem(),
                        request.relatedParty());

        String canonicalJson = mapper.toCanonicalJson(normalized);
        Map<String, Object> result =
                orchestrator.processIncomingOrder(canonicalJson, "JSON", "CRM", tenantId, autoAssign);
        String workOrderId = String.valueOf(result.get("order_id"));

        OrderDocument order =
                orderRepository
                        .findById(workOrderId)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found after create"));

        persistLink(crmOrderId, externalId, workOrderId);
        crmStatusSyncService.onWorkOrderCreated(workOrderId, externalId, crmOrderId, correlationId);
        notifyInProgressIfNeeded(workOrderId, String.valueOf(result.get("status")), correlationId);

        return enrich(mapper.toWorkOrder(order), normalized);
    }

    public List<WorkOrder> list() {
        List<WorkOrder> orders = new ArrayList<>();
        for (OrderDocument doc : orderRepository.findAll(null, null, 0, 200)) {
            if (SOURCE.equals(doc.getSource()) || "CRM".equals(doc.getSource())) {
                orders.add(mapper.toWorkOrder(doc));
            }
        }
        return orders;
    }

    public WorkOrder get(String id) {
        OrderDocument order =
                orderRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found: " + id));
        return mapper.toWorkOrder(order);
    }

    public WorkOrder patch(String id, Map<String, Object> patch) {
        OrderDocument order =
                orderRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found: " + id));
        if (patch.containsKey("state")) {
            String newInternal = Tmf697StateMapper.toInternalState(String.valueOf(patch.get("state")));
            order.setStatus(newInternal);
            order.setUpdatedAt(Instant.now());
            orderRepository.save(order);
            crmStatusSyncService.onOrderStatusChanged(id, newInternal);
        }
        if (patch.containsKey("description")) {
            order.setDescription(String.valueOf(patch.get("description")));
            order.setUpdatedAt(Instant.now());
            orderRepository.save(order);
        }
        return mapper.toWorkOrder(order);
    }

    public void delete(String id) {
        OrderDocument order =
                orderRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found: " + id));
        order.setStatus("cancelled");
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);
        crmStatusSyncService.onOrderStatusChanged(id, "cancelled");
    }

    public CancelWorkOrder createCancel(String workOrderId, String reason) {
        OrderDocument order =
                orderRepository
                        .findById(workOrderId)
                        .orElseThrow(() -> new ResourceNotFoundException("Work order not found: " + workOrderId));
        order.setStatus("cancelled");
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);
        crmStatusSyncService.onOrderStatusChanged(workOrderId, "cancelled");

        CancelWorkOrder cancel =
                new CancelWorkOrder(
                        "cancel-" + workOrderId,
                        "/tmf-api/workOrderManagement/v4/cancelWorkOrder/cancel-" + workOrderId,
                        reason,
                        "done",
                        new WorkOrderRef(workOrderId, "/tmf-api/workOrderManagement/v4/workOrder/" + workOrderId));
        cancelOrders.put(cancel.id(), cancel);
        return cancel;
    }

    public CancelWorkOrder getCancel(String cancelId) {
        CancelWorkOrder cancel = cancelOrders.get(cancelId);
        if (cancel == null) {
            throw new ResourceNotFoundException("Cancel work order not found: " + cancelId);
        }
        return cancel;
    }

    public List<CancelWorkOrder> listCancels() {
        return new ArrayList<>(cancelOrders.values());
    }

    private void persistLink(String crmOrderId, String externalId, String workOrderId) {
        CrmWorkOrderLinkDocument link = new CrmWorkOrderLinkDocument();
        link.setCrmOrderId(crmOrderId != null ? crmOrderId : externalId);
        link.setWorkOrderId(workOrderId);
        link.setTmfExternalId(externalId);
        linkRepository.save(link);
    }

    private static void validateCreate(WorkOrder request) {
        if (request == null) {
            throw new BusinessRuleViolationException("Work order body is required");
        }
        if (request.externalId() == null || request.externalId().isBlank()) {
            throw new BusinessRuleViolationException("externalId is required");
        }
        if (request.workOrderItem() == null || request.workOrderItem().isEmpty()) {
            throw new BusinessRuleViolationException("At least one workOrderItem is required");
        }
    }

    private void notifyInProgressIfNeeded(String workOrderId, String status, String correlationId) {
        if ("in_progress".equalsIgnoreCase(status)) {
            crmStatusSyncService.onTaskStartedIfNeeded(workOrderId, correlationId);
        }
    }

    private WorkOrder enrich(WorkOrder base, WorkOrder request) {
        return new WorkOrder(
                base.id(),
                base.href(),
                request.description() != null ? request.description() : base.description(),
                base.externalId(),
                request.priority() != null ? request.priority() : base.priority(),
                base.state(),
                request.requestedCompletionDate(),
                request.workOrderItem(),
                request.relatedParty());
    }
}
