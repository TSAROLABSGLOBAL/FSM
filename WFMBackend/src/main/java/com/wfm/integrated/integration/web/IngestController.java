package com.wfm.integrated.integration.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.integration.ingestion.OrderIngestionOrchestrator;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.order.web.dto.OrderCreateRequest;
import com.wfm.integrated.order.web.dto.OrderResponseDto;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ingest")
public class IngestController {

    private static final Logger log = LoggerFactory.getLogger(IngestController.class);

    private final OrderIngestionOrchestrator orchestrator;
    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    public IngestController(
            OrderIngestionOrchestrator orchestrator, OrderService orderService, ObjectMapper objectMapper) {
        this.orchestrator = orchestrator;
        this.orderService = orderService;
        this.objectMapper = objectMapper;
    }

    @PostMapping(value = "/xml", consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
    public Map<String, Object> ingestXml(
            @RequestBody String payload,
            @RequestParam(defaultValue = "XML") String source,
            @RequestParam(defaultValue = "default") String tenant_id,
            @RequestParam(defaultValue = "true") boolean auto_assign) {
        log.info("POST /ingest/xml source={} tenant={} auto_assign={}", source, tenant_id, auto_assign);
        String normalized = payload != null ? payload.stripLeading() : "";
        Map<String, Object> result =
                orchestrator.processIncomingOrder(normalized, "XML", source, tenant_id, auto_assign);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "success");
        response.put("message", "Order processed successfully");
        response.putAll(result);
        return response;
    }

    @PostMapping("/osm")
    public Map<String, Object> ingestOsm(
            @RequestBody Map<String, Object> payload,
            @RequestParam(defaultValue = "false") boolean dry_run,
            @RequestParam(defaultValue = "true") boolean orchestrate,
            @RequestParam(defaultValue = "false") boolean split_jobs,
            @RequestParam(defaultValue = "true") boolean auto_schedule) {
        log.info("POST /ingest/osm dry_run={} orchestrate={}", dry_run, orchestrate);
        if (dry_run) {
            return Map.of("status", "validated", "canonical", payload);
        }
        String tenantId =
                String.valueOf(payload.getOrDefault("tenantId", payload.getOrDefault("tenant_id", "default")));
        if (orchestrate) {
            try {
                String json = objectMapper.writeValueAsString(payload);
                Map<String, Object> result =
                        orchestrator.processIncomingOrder(json, "JSON", "OSM", tenantId, auto_schedule);
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("status", "success");
                response.put("message", "Order processed successfully");
                response.putAll(result);
                response.put("orchestrate", true);
                response.put("auto_scheduled", auto_schedule);
                response.put("split_jobs", split_jobs);
                return response;
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new IllegalArgumentException("Invalid OSM payload: " + ex.getMessage(), ex);
            }
        }
        String externalId =
                String.valueOf(
                        payload.getOrDefault(
                                "externalId", payload.getOrDefault("external_id", "osm-" + System.currentTimeMillis())));
        OrderResponseDto order =
                orderService.createOrder(
                        new OrderCreateRequest(
                                externalId,
                                "OSM",
                                payload,
                                null,
                                "JSON",
                                String.valueOf(payload.getOrDefault("priority", "medium")),
                                String.valueOf(payload.getOrDefault("description", "OSM Order " + externalId)),
                                payload.get("customerId") != null
                                        ? String.valueOf(payload.get("customerId"))
                                        : null,
                                "default",
                                "pending"));
        return Map.of(
                "status", "accepted",
                "order", order,
                "orchestrate", orchestrate,
                "auto_scheduled", auto_schedule,
                "split_jobs", split_jobs);
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponseDto getOrderStatus(@PathVariable String orderId) {
        return orderService.getOrder(orderId);
    }

    @GetMapping("/orders/{orderId}/details")
    public Map<String, Object> getOrderDetails(@PathVariable String orderId) {
        return orderService.getOrderWithDetails(orderId);
    }

    @PostMapping("/orders/{orderId}/refresh")
    public OrderResponseDto refreshOrder(@PathVariable String orderId) {
        return orderService.refreshOrderProgress(orderId);
    }
}
