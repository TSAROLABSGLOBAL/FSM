package com.wfm.integrated.order.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.order.web.dto.OrderCreateRequest;
import com.wfm.integrated.order.web.dto.OrderResponseDto;
import com.wfm.integrated.order.web.dto.OrderUpdateRequest;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.phase.OperationalPhaseMapper;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import com.wfm.integrated.territory.TerritoryEnrichmentService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final ProcessService processService;
    private final ObjectMapper objectMapper;
    private final ProcessKeyResolver processKeyResolver;
    private final TerritoryEnrichmentService territoryEnrichmentService;

    public OrderService(
            OrderRepository orderRepository,
            ProcessService processService,
            ObjectMapper objectMapper,
            ProcessKeyResolver processKeyResolver,
            TerritoryEnrichmentService territoryEnrichmentService) {
        this.orderRepository = orderRepository;
        this.processService = processService;
        this.objectMapper = objectMapper;
        this.processKeyResolver = processKeyResolver;
        this.territoryEnrichmentService = territoryEnrichmentService;
    }

    public OrderResponseDto createOrder(OrderCreateRequest request) {
        OrderDocument doc = new OrderDocument();
        doc.setExternalId(request.externalId());
        doc.setSource(request.source());
        doc.setPayload(request.payload() != null ? new HashMap<>(request.payload()) : new HashMap<>());
        doc.setRawPayload(request.rawPayload());
        doc.setPayloadType(request.payloadType());
        doc.setPriority(request.priority() != null ? request.priority() : "medium");
        doc.setDescription(request.description());
        doc.setCustomerId(request.customerId());
        doc.setTenantId(request.tenantId() != null ? request.tenantId() : "default");
        doc.setStatus(request.status() != null ? request.status() : "pending");
        doc.setOperationalPhase(OperationalPhaseMapper.defaultPhaseForStatus(doc.getStatus()));
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        territoryEnrichmentService.enrichOrder(doc);
        OrderDocument saved = orderRepository.save(doc);
        triggerProcessIdentification(saved);
        return toDto(saved);
    }

    public OrderResponseDto getOrder(String orderId) {
        log.debug("Fetching order id={}", orderId);
        return orderRepository
                .findById(orderId)
                .map(this::toDto)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    public Map<String, Object> getOrderWithDetails(String orderId) {
        OrderDocument order =
                orderRepository
                        .findById(orderId)
                        .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        String tenantId = order.getTenantId() != null ? order.getTenantId() : "default";
        List<ProcessInstanceResponse> processes =
                processService.getProcessInstancesByOrder(order.getId(), tenantId);

        int totalTasks = 0;
        int completedTasks = 0;
        List<Map<String, Object>> processMaps = new ArrayList<>();
        for (ProcessInstanceResponse instance : processes) {
            List<TaskInstanceResponse> tasks =
                    processService.getTaskInstancesByProcess(instance.id(), tenantId);
            totalTasks += tasks.size();
            completedTasks += tasks.stream().filter(t -> "completed".equals(t.status())).count();
            Map<String, Object> instanceMap = objectMapper.convertValue(instance, Map.class);
            instanceMap.put("tasks", tasks);
            processMaps.add(instanceMap);
        }

        order.setProcessInstances(processMaps);
        order.setTotalTasks(totalTasks);
        order.setCompletedTasks(completedTasks);
        if (totalTasks > 0
                && completedTasks >= totalTasks
                && processService.faultyDeviceWarehouseReturnAllowsClose(order.getId(), tenantId)) {
            order.setStatus("completed");
        } else if (totalTasks > 0 && completedTasks > 0) {
            order.setStatus("in_progress");
        }
        order.setUpdatedAt(Instant.now());
        orderRepository.save(order);

        Map<String, Object> response = objectMapper.convertValue(toDto(order), Map.class);
        response.put("process_instances", processMaps);
        response.put("total_tasks", totalTasks);
        response.put("completed_tasks", completedTasks);
        return response;
    }

    public OrderResponseDto refreshOrderProgress(String orderId) {
        Map<String, Object> details = getOrderWithDetails(orderId);
        int totalTasks = ((Number) details.getOrDefault("total_tasks", 0)).intValue();
        int completedTasks = ((Number) details.getOrDefault("completed_tasks", 0)).intValue();
        String status;
        if (totalTasks == 0) {
            status = "pending";
        } else if (completedTasks == totalTasks) {
            status = "completed";
        } else {
            status = "in_progress";
        }
        return updateOrderStatus(orderId, status);
    }

    public OrderResponseDto updateOrderStatus(String orderId, String status) {
        OrderDocument doc =
                orderRepository
                        .findById(orderId)
                        .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        doc.setStatus(status);
        doc.setOperationalPhase(OperationalPhaseMapper.defaultPhaseForStatus(status));
        doc.setUpdatedAt(Instant.now());
        return toDto(orderRepository.save(doc));
    }

    public Optional<OrderResponseDto> updateOrder(String orderId, OrderUpdateRequest update) {
        return orderRepository
                .findById(orderId)
                .map(
                        doc -> {
                            if (update.status() != null) {
                                doc.setStatus(update.status());
                            }
                            if (update.operationalPhase() != null) {
                                doc.setOperationalPhase(
                                        OperationalPhase.parse(update.operationalPhase()).wireValue());
                            } else if (update.status() != null) {
                                doc.setOperationalPhase(
                                        OperationalPhaseMapper.defaultPhaseForStatus(update.status()));
                            }
                            if (update.payload() != null) {
                                doc.setPayload(new HashMap<>(update.payload()));
                            }
                            if (update.priority() != null) {
                                doc.setPriority(update.priority());
                            }
                            if (update.description() != null) {
                                doc.setDescription(update.description());
                            }
                            if (update.totalTasks() != null) {
                                doc.setTotalTasks(update.totalTasks());
                            }
                            if (update.completedTasks() != null) {
                                doc.setCompletedTasks(update.completedTasks());
                            }
                            doc.setUpdatedAt(Instant.now());
                            return toDto(orderRepository.save(doc));
                        });
    }

    public List<OrderResponseDto> listOrders(String status, String search, int skip, int limit) {
        log.debug("Listing orders status={} skip={} limit={}", status, skip, limit);
        return orderRepository.findAll(status, search, skip, limit).stream()
                .map(this::toDto)
                .toList();
    }

    public OrderDocument saveDocument(OrderDocument doc) {
        if (doc.getCreatedAt() == null) {
            doc.setCreatedAt(Instant.now());
        }
        doc.setUpdatedAt(Instant.now());
        territoryEnrichmentService.enrichOrder(doc);
        return orderRepository.save(doc);
    }

    private void triggerProcessIdentification(OrderDocument order) {
        String processId =
                processKeyResolver.resolveFromPayload(order.getPayload()).orElse(null);
        if (processId == null) {
            return;
        }
        String tenantId = order.getTenantId() != null ? order.getTenantId() : "default";
        try {
            var response =
                    processService.executeProcess(
                            new ProcessExecutionRequest(
                                    processId,
                                    order.getId(),
                                    null,
                                    Map.of("order_id", order.getId(), "payload", order.getPayload()),
                                    order.getPriority(),
                                    true),
                            tenantId);
            if (response != null && response.processInstanceId() != null) {
                List<String> processes =
                        order.getProcesses() != null
                                ? new ArrayList<>(order.getProcesses())
                                : new ArrayList<>();
                processes.add(response.processInstanceId());
                order.setProcesses(processes);
                order.setTotalTasks(
                        response.createdTasks() != null ? response.createdTasks().size() : 0);
                order.setStatus("in_progress");
                order.setUpdatedAt(Instant.now());
                orderRepository.save(order);
            }
        } catch (RuntimeException ex) {
            log.warn("Process identification failed for order {}: {}", order.getId(), ex.getMessage());
        }
    }

    private OrderResponseDto toDto(OrderDocument doc) {
        String id = doc.getId();
        return new OrderResponseDto(
                id,
                doc.getTenantId(),
                doc.getExternalId(),
                doc.getSource(),
                doc.getPayload(),
                doc.getRawPayload(),
                doc.getPayloadType(),
                doc.getPriority(),
                doc.getDescription(),
                doc.getCustomerId(),
                doc.getStatus(),
                doc.getProcesses(),
                doc.getProcessInstances(),
                doc.getIdentifiedProcesses(),
                doc.getIdentifiedTasks(),
                doc.getTotalTasks(),
                doc.getCompletedTasks(),
                doc.getResponseData(),
                doc.getCreatedAt(),
                doc.getUpdatedAt(),
                doc.getCreatedBy(),
                doc.getUpdatedBy(),
                OperationalPhaseMapper.effectivePhase(doc.getOperationalPhase(), doc.getStatus()));
    }

}
