package com.wfm.integrated.integration.crm.web;

import com.wfm.integrated.integration.crm.CrmCallbackClient;
import com.wfm.integrated.integration.crm.CrmOrderStatusService;
import com.wfm.integrated.integration.crm.CrmToTmf697Translator;
import com.wfm.integrated.integration.crm.repository.CrmIntegrationEventRepository;
import com.wfm.integrated.integration.tmf697.Tmf697WorkOrderService;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/integration/crm")
public class CrmOrderWebhookController {

    private final CrmToTmf697Translator translator;
    private final Tmf697WorkOrderService workOrderService;
    private final CrmCallbackClient callbackClient;
    private final CrmIntegrationEventRepository eventRepository;
    private final CrmOrderStatusService orderStatusService;

    public CrmOrderWebhookController(
            CrmToTmf697Translator translator,
            Tmf697WorkOrderService workOrderService,
            CrmCallbackClient callbackClient,
            CrmIntegrationEventRepository eventRepository,
            CrmOrderStatusService orderStatusService) {
        this.translator = translator;
        this.workOrderService = workOrderService;
        this.callbackClient = callbackClient;
        this.eventRepository = eventRepository;
        this.orderStatusService = orderStatusService;
    }

    @PostMapping("/orders")
    public ResponseEntity<Map<String, Object>> onOrderCreated(
            @RequestBody Map<String, Object> payload,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign,
            @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
        String eventType = String.valueOf(payload.getOrDefault("eventType", "orderCreated"));
        String corr = correlationId != null ? correlationId : stringValue(payload.get("correlationId"));
        String crmOrderId = stringValue(payload.get("crmOrderId"));
        if (crmOrderId == null) {
            crmOrderId = stringValue(payload.get("id"));
        }

        callbackClient.recordInboundEvent(eventType, crmOrderId, corr, payload);

        WorkOrder tmfRequest = translator.translate(payload);
        WorkOrder created =
                workOrderService.createFromCrm(crmOrderId, tmfRequest, tenant_id, auto_assign, corr);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("crmOrderId", crmOrderId);
        response.put("workOrderId", created.id());
        response.put("externalId", created.externalId());
        response.put("state", created.state());
        response.put("href", created.href());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/orders/{crmOrderId}")
    public Map<String, Object> getOrderStatus(@PathVariable String crmOrderId) {
        return orderStatusService.getOrderStatus(crmOrderId);
    }

    @GetMapping("/events")
    public List<Map<String, Object>> listEvents(@RequestParam(required = false) String crmOrderId) {
        return eventRepository.findByCrmOrderId(crmOrderId).stream()
                .map(
                        event -> {
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("id", event.getId());
                            row.put("direction", event.getDirection());
                            row.put("eventType", event.getEventType());
                            row.put("crmOrderId", event.getCrmOrderId());
                            row.put("workOrderId", event.getWorkOrderId());
                            row.put("correlationId", event.getCorrelationId());
                            row.put("payload", event.getPayload());
                            row.put("createdAt", event.getCreatedAt());
                            return row;
                        })
                .collect(Collectors.toList());
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
