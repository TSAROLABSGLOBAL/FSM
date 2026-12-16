package com.wfm.integrated.integration.crm;

import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.crm.repository.CrmWorkOrderLinkRepository;
import com.wfm.integrated.integration.tmf697.Tmf697StateMapper;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class CrmStatusSyncService {

    private final CrmCallbackClient callbackClient;
    private final CrmWorkOrderLinkRepository linkRepository;
    private final CrmIntegrationEventRepository eventRepository;
    private final OrderRepository orderRepository;
    private final CrmTroubleTicketStatusSyncService troubleTicketStatusSyncService;
    private final CrmCallbackEnrichmentService enrichmentService;

    public CrmStatusSyncService(
            CrmCallbackClient callbackClient,
            CrmWorkOrderLinkRepository linkRepository,
            CrmIntegrationEventRepository eventRepository,
            OrderRepository orderRepository,
            CrmTroubleTicketStatusSyncService troubleTicketStatusSyncService,
            CrmCallbackEnrichmentService enrichmentService) {
        this.callbackClient = callbackClient;
        this.linkRepository = linkRepository;
        this.eventRepository = eventRepository;
        this.orderRepository = orderRepository;
        this.troubleTicketStatusSyncService = troubleTicketStatusSyncService;
        this.enrichmentService = enrichmentService;
    }

    public void onWorkOrderCreated(
            String workOrderId, String externalId, String crmOrderId, String correlationId) {
        callbackClient.notifyWorkOrderCreated(
                workOrderId,
                externalId,
                crmOrderId,
                "acknowledged",
                correlationId);
    }

    public void onOrderStatusChanged(String workOrderId, String internalStatus) {
        onOrderStatusChanged(workOrderId, internalStatus, null);
    }

    public void onOrderStatusChanged(String workOrderId, String internalStatus, String correlationId) {
        Optional<OrderDocument> orderOpt = orderRepository.findById(workOrderId);
        if (orderOpt.isEmpty()) {
            return;
        }
        OrderDocument order = orderOpt.get();
        String tmfState = Tmf697StateMapper.toTmfState(internalStatus);
        String crmOrderId =
                linkRepository
                        .findByWorkOrderId(workOrderId)
                        .map(CrmWorkOrderLinkDocument::getCrmOrderId)
                        .orElse(null);
        String corr = resolveCorrelationId(crmOrderId, correlationId);
        String phase =
                order.getOperationalPhase() != null ? order.getOperationalPhase() : internalStatus;
        Map<String, Object> extensions = enrichmentService.buildExtensions(workOrderId, phase);
        callbackClient.notifyWorkOrderStateChange(
                workOrderId,
                order.getExternalId(),
                crmOrderId,
                tmfState,
                corr,
                extensions);
        troubleTicketStatusSyncService.onWorkOrderStatusChanged(
                workOrderId, internalStatus, corr);
    }

    /**
     * Emits a state-change milestone for an operational phase. TMF {@code state} is the coarse
     * mapped value; {@code extensions.operationalPhase} carries the fine-grained phase.
     */
    public void onOperationalMilestone(
            String workOrderId, String operationalPhase, String correlationId) {
        if (workOrderId == null || workOrderId.isBlank() || operationalPhase == null) {
            return;
        }
        if (linkRepository.findByWorkOrderId(workOrderId).isEmpty()) {
            return;
        }
        if (alreadyEmittedPhase(workOrderId, operationalPhase)) {
            return;
        }
        Optional<OrderDocument> orderOpt = orderRepository.findById(workOrderId);
        if (orderOpt.isEmpty()) {
            return;
        }
        OrderDocument order = orderOpt.get();
        String tmfState = Tmf697StateMapper.toTmfState(operationalPhase);
        String crmOrderId =
                linkRepository
                        .findByWorkOrderId(workOrderId)
                        .map(CrmWorkOrderLinkDocument::getCrmOrderId)
                        .orElse(null);
        String corr = resolveCorrelationId(crmOrderId, correlationId);
        Map<String, Object> extensions =
                enrichmentService.buildExtensions(workOrderId, operationalPhase);
        callbackClient.notifyWorkOrderStateChange(
                workOrderId,
                order.getExternalId(),
                crmOrderId,
                tmfState,
                corr,
                extensions);
    }

    public void onTaskStarted(String workOrderId, String correlationId) {
        onOrderStatusChanged(workOrderId, "in_progress", correlationId);
    }

    /** Sends inProgress callback only once per work order (idempotent for assign + orchestrator). */
    public void onTaskStartedIfNeeded(String workOrderId, String correlationId) {
        if (workOrderId == null || workOrderId.isBlank()) {
            return;
        }
        if (linkRepository.findByWorkOrderId(workOrderId).isEmpty()) {
            return;
        }
        List<CrmIntegrationEventDocument> events =
                eventRepository.findByCrmOrderId(
                        linkRepository
                                .findByWorkOrderId(workOrderId)
                                .map(CrmWorkOrderLinkDocument::getCrmOrderId)
                                .orElse(null));
        boolean alreadyInProgress =
                events.stream()
                        .filter(e -> "outbound".equals(e.getDirection()))
                        .filter(e -> "workOrderStateChangeEvent".equals(e.getEventType()))
                        .anyMatch(
                                e -> {
                                    Object payload = e.getPayload();
                                    if (!(payload instanceof Map<?, ?> map)) {
                                        return false;
                                    }
                                    Object eventObj = map.get("event");
                                    if (!(eventObj instanceof Map<?, ?> eventMap)) {
                                        return false;
                                    }
                                    Object wo = eventMap.get("workOrder");
                                    if (!(wo instanceof Map<?, ?> woMap)) {
                                        return false;
                                    }
                                    return "inProgress".equals(String.valueOf(woMap.get("state")));
                                });
        if (!alreadyInProgress) {
            onTaskStarted(workOrderId, correlationId);
        }
    }

    private boolean alreadyEmittedPhase(String workOrderId, String operationalPhase) {
        String crmOrderId =
                linkRepository
                        .findByWorkOrderId(workOrderId)
                        .map(CrmWorkOrderLinkDocument::getCrmOrderId)
                        .orElse(null);
        return eventRepository.findByCrmOrderId(crmOrderId).stream()
                .filter(e -> "outbound".equals(e.getDirection()))
                .filter(e -> "workOrderStateChangeEvent".equals(e.getEventType()))
                .anyMatch(
                        e -> {
                            Object payload = e.getPayload();
                            if (!(payload instanceof Map<?, ?> map)) {
                                return false;
                            }
                            Object eventObj = map.get("event");
                            if (!(eventObj instanceof Map<?, ?> eventMap)) {
                                return false;
                            }
                            Object wo = eventMap.get("workOrder");
                            if (!(wo instanceof Map<?, ?> woMap)) {
                                return false;
                            }
                            Object ext = woMap.get("extensions");
                            if (!(ext instanceof Map<?, ?> extMap)) {
                                return false;
                            }
                            return operationalPhase.equals(
                                    String.valueOf(extMap.get("operationalPhase")));
                        });
    }

    private String resolveCorrelationId(String crmOrderId, String provided) {
        if (provided != null && !provided.isBlank()) {
            return provided;
        }
        return eventRepository.findByCrmOrderId(crmOrderId).stream()
                .filter(e -> e.getCorrelationId() != null && !e.getCorrelationId().isBlank())
                .map(CrmIntegrationEventDocument::getCorrelationId)
                .findFirst()
                .orElse(null);
    }
}
