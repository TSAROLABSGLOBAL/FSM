package com.wfm.integrated.integration.crm;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.crm.domain.CrmIntegrationEventDocument;
import com.wfm.integrated.integration.crm.domain.CrmWorkOrderLinkDocument;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.crm.repository.CrmWorkOrderLinkRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Read model for CRM sync status. Used by {@code GET /integration/crm/orders/{id}} and proxied
 * through WireMock {@code GET /crm/api/v1/customerOrders/{id}} in local POC. A real CRM stores
 * this state when it receives callbacks at {@code CRM_CALLBACK_URL}.
 */
@Service
public class CrmOrderStatusService {

    private final CrmWorkOrderLinkRepository linkRepository;
    private final CrmIntegrationEventRepository eventRepository;

    public CrmOrderStatusService(
            CrmWorkOrderLinkRepository linkRepository, CrmIntegrationEventRepository eventRepository) {
        this.linkRepository = linkRepository;
        this.eventRepository = eventRepository;
    }

    public Map<String, Object> getOrderStatus(String crmOrderId) {
        Optional<CrmWorkOrderLinkDocument> link = linkRepository.findByCrmOrderId(crmOrderId);
        List<CrmIntegrationEventDocument> events = eventRepository.findByCrmOrderId(crmOrderId);

        if (link.isEmpty() && events.isEmpty()) {
            throw new ResourceNotFoundException("CRM order not found: " + crmOrderId);
        }

        String fsmWorkOrderId = link.map(CrmWorkOrderLinkDocument::getWorkOrderId).orElse(null);
        String syncStatus = deriveSyncStatus(events);
        Instant lastSyncAt = events.isEmpty() ? null : events.get(0).getCreatedAt();
        String lastEventType = events.isEmpty() ? null : events.get(0).getEventType();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("crmOrderId", crmOrderId);
        response.put("status", link.isPresent() || hasOutboundEvent(events) ? "linked" : "created");
        response.put("syncStatus", syncStatus);
        response.put("fsmWorkOrderId", fsmWorkOrderId);
        response.put("lastEventType", lastEventType);
        response.put("lastSyncAt", lastSyncAt);
        response.put(
                "callbackContract",
                "Real CRM: implement POST receiver at CRM_CALLBACK_URL with workOrderCreateEvent and workOrderStateChangeEvent");
        return response;
    }

    private static boolean hasOutboundEvent(List<CrmIntegrationEventDocument> events) {
        return events.stream().anyMatch(e -> "outbound".equals(e.getDirection()));
    }

    private static String deriveSyncStatus(List<CrmIntegrationEventDocument> events) {
        for (CrmIntegrationEventDocument event : events) {
            if (!"outbound".equals(event.getDirection())) {
                continue;
            }
            String state = extractWorkOrderState(event);
            if (state != null && !state.isBlank()) {
                return state;
            }
            if ("workOrderCreateEvent".equals(event.getEventType())) {
                return "acknowledged";
            }
        }
        return "created";
    }

    @SuppressWarnings("unchecked")
    private static String extractWorkOrderState(CrmIntegrationEventDocument event) {
        Map<String, Object> payload = event.getPayload();
        if (payload == null) {
            return null;
        }
        Object eventObj = payload.get("event");
        if (!(eventObj instanceof Map<?, ?> eventMap)) {
            return null;
        }
        Object workOrderObj = ((Map<String, Object>) eventMap).get("workOrder");
        if (!(workOrderObj instanceof Map<?, ?> workOrderMap)) {
            return null;
        }
        Object state = ((Map<String, Object>) workOrderMap).get("state");
        return state != null ? String.valueOf(state) : null;
    }
}
