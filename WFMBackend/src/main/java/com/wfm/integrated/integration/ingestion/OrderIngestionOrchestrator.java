package com.wfm.integrated.integration.ingestion;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.service.OrderService;
import com.wfm.integrated.order.service.ProcessKeyResolver;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Turns inbound CRM / OSM / XML payloads into work orders and starts the matching BPMN
 * process via {@link ProcessService#executeProcess}. Extraction-rule task creation remains
 * only as a legacy fallback when no process key can be resolved or BPMN start fails.
 */
@Service
public class OrderIngestionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(OrderIngestionOrchestrator.class);

    private final OrderProcessorService orderProcessorService;
    private final OrderService orderService;
    private final ProcessService processService;
    private final ProcessKeyResolver processKeyResolver;

    public OrderIngestionOrchestrator(
            OrderProcessorService orderProcessorService,
            OrderService orderService,
            ProcessService processService,
            ProcessKeyResolver processKeyResolver) {
        this.orderProcessorService = orderProcessorService;
        this.orderService = orderService;
        this.processService = processService;
        this.processKeyResolver = processKeyResolver;
    }

    public Map<String, Object> processIncomingOrder(
            String payload, String payloadType, String source, String tenantId, boolean autoAssign) {
        Map<String, Object> processed =
                orderProcessorService.processOrder(payload, payloadType, tenantId);

        OrderDocument order =
                orderService.saveDocument(
                        buildOrder(processed, payload, payloadType, source, tenantId));
        String orderId = order.getId();

        List<Map<String, Object>> processResults = new ArrayList<>();
        List<Map<String, Object>> identifiedProcesses = castMapList(processed.get("identified_processes"));
        List<Map<String, Object>> identifiedTasks = castMapList(processed.get("identified_tasks"));
        Map<String, Object> parsedPayload = castMap(processed.get("parsed_payload"));
        String priority = String.valueOf(processed.getOrDefault("priority", "medium"));
        Map<String, Object> location = castMap(processed.get("location"));

        List<String> processKeys = resolveProcessKeys(parsedPayload, identifiedProcesses);
        if (processKeys.isEmpty() && !identifiedProcesses.isEmpty()) {
            log.warn(
                    "No BPMN process key resolved for order {}; falling back to extraction-rule tasks",
                    orderId);
            for (Map<String, Object> processConfig : identifiedProcesses) {
                Map<String, Object> result =
                        createProcessWithTasksLegacy(
                                processConfig,
                                orderId,
                                identifiedTasks,
                                parsedPayload,
                                priority,
                                location,
                                tenantId,
                                autoAssign);
                if (result != null) {
                    processResults.add(result);
                }
            }
        } else {
            for (String processKey : processKeys) {
                Map<String, Object> result =
                        startBpmnProcess(
                                processKey,
                                orderId,
                                parsedPayload,
                                priority,
                                location,
                                tenantId,
                                autoAssign,
                                identifiedProcesses,
                                identifiedTasks);
                if (result != null) {
                    processResults.add(result);
                }
            }
        }

        List<String> processIds =
                processResults.stream()
                        .map(r -> String.valueOf(r.get("process_instance_id")))
                        .filter(id -> id != null && !id.isBlank() && !"null".equals(id))
                        .toList();
        int totalTasks =
                processResults.stream()
                        .mapToInt(r -> ((List<?>) r.getOrDefault("task_ids", List.of())).size())
                        .sum();

        order.setProcesses(new ArrayList<>(processIds));
        order.setIdentifiedProcesses(identifiedProcesses);
        order.setIdentifiedTasks(identifiedTasks);
        order.setTotalTasks(totalTasks);
        order.setStatus(processIds.isEmpty() ? "pending" : "in_progress");
        orderService.saveDocument(order);

        return Map.of(
                "order_id", orderId,
                "external_id", order.getExternalId(),
                "status", order.getStatus(),
                "processes_created", processResults.size(),
                "tasks_created", totalTasks,
                "process_results", processResults);
    }

    private List<String> resolveProcessKeys(
            Map<String, Object> parsedPayload, List<Map<String, Object>> identifiedProcesses) {
        List<String> keys = new ArrayList<>();
        processKeyResolver.resolveFromPayload(parsedPayload).ifPresent(keys::add);
        if (!keys.isEmpty()) {
            return keys;
        }
        for (Map<String, Object> processConfig : identifiedProcesses) {
            String identified =
                    String.valueOf(processConfig.getOrDefault("process_id", processConfig.get("process_name")));
            String normalized = processKeyResolver.normalizeIdentifiedProcessId(identified);
            if (normalized != null && !normalized.isBlank() && !keys.contains(normalized)) {
                keys.add(normalized);
            }
        }
        return keys;
    }

    private Map<String, Object> startBpmnProcess(
            String processKey,
            String orderId,
            Map<String, Object> parsedPayload,
            String priority,
            Map<String, Object> location,
            String tenantId,
            boolean autoAssign,
            List<Map<String, Object>> identifiedProcesses,
            List<Map<String, Object>> identifiedTasks) {
        Map<String, Object> inputData = new HashMap<>();
        inputData.put("order_id", orderId);
        if (parsedPayload != null) {
            inputData.put("payload", parsedPayload);
        }
        if (location != null && !location.isEmpty()) {
            inputData.put("location", location);
        }

        try {
            ProcessExecutionResponse response =
                    processService.executeProcess(
                            new ProcessExecutionRequest(
                                    processKey, orderId, null, inputData, priority, autoAssign),
                            tenantId);
            List<String> taskIds =
                    response.createdTasks() != null ? response.createdTasks() : List.of();
            log.info(
                    "Started BPMN process key={} for order {} → instance {} ({} task(s))",
                    processKey,
                    orderId,
                    response.processInstanceId(),
                    taskIds.size());
            Map<String, Object> result = new HashMap<>();
            result.put("process_instance_id", response.processInstanceId());
            result.put("process_name", processKey);
            result.put("process_key", processKey);
            result.put("execution_mode", "BPMN");
            result.put("status", response.status());
            result.put("task_ids", taskIds);
            return result;
        } catch (RuntimeException ex) {
            log.warn(
                    "BPMN executeProcess failed for key={} order {}: {} — trying legacy extraction tasks",
                    processKey,
                    orderId,
                    ex.getMessage());
            if (identifiedProcesses.isEmpty()) {
                return null;
            }
            Map<String, Object> processConfig = new HashMap<>(identifiedProcesses.get(0));
            processConfig.putIfAbsent("process_id", processKey);
            processConfig.putIfAbsent("process_name", processKey);
            return createProcessWithTasksLegacy(
                    processConfig,
                    orderId,
                    identifiedTasks,
                    parsedPayload,
                    priority,
                    location,
                    tenantId,
                    autoAssign);
        }
    }

    private OrderDocument buildOrder(
            Map<String, Object> processed,
            String payload,
            String payloadType,
            String source,
            String tenantId) {
        OrderDocument doc = new OrderDocument();
        doc.setTenantId(tenantId);
        doc.setExternalId(
                String.valueOf(
                        processed.getOrDefault("external_id", "xml-" + System.currentTimeMillis())));
        doc.setSource(source);
        Map<String, Object> orderPayload = new HashMap<>(castMap(processed.get("parsed_payload")));
        Map<String, Object> location = castMap(processed.get("location"));
        if (!location.isEmpty()) {
            orderPayload.put("location", location);
        }
        doc.setPayload(orderPayload);
        doc.setRawPayload(payload);
        doc.setPayloadType(payloadType);
        doc.setIdentifiedProcesses(castMapList(processed.get("identified_processes")));
        doc.setIdentifiedTasks(castMapList(processed.get("identified_tasks")));
        doc.setPriority(String.valueOf(processed.getOrDefault("priority", "medium")));
        doc.setDescription(processed.get("description") != null ? String.valueOf(processed.get("description")) : null);
        doc.setCustomerId(processed.get("customer_id") != null ? String.valueOf(processed.get("customer_id")) : null);
        doc.setStatus("pending");
        return doc;
    }

    /**
     * Legacy path: materialize tasks from extraction rules without starting BPMN. Kept so
     * ingest does not fail hard when no definition/template exists yet.
     */
    private Map<String, Object> createProcessWithTasksLegacy(
            Map<String, Object> processConfig,
            String orderId,
            List<Map<String, Object>> tasks,
            Map<String, Object> parsedPayload,
            String priority,
            Map<String, Object> location,
            String tenantId,
            boolean autoAssign) {
        String processName = String.valueOf(processConfig.getOrDefault("process_name", "Unknown Process"));
        String processId = String.valueOf(processConfig.getOrDefault("process_id", processName));

        ProcessInstanceResponse instance =
                processService.createProcessInstance(
                        new ProcessInstanceCreate(
                                processId,
                                orderId,
                                parsedPayload != null ? parsedPayload : Map.of(),
                                priority,
                                location,
                                "in_progress"),
                        tenantId);

        List<String> taskIds = new ArrayList<>();
        for (Map<String, Object> taskConfig : tasks) {
            String taskName = String.valueOf(taskConfig.getOrDefault("task_name", "Unknown Task"));
            TaskInstanceResponse task =
                    processService.createTaskInstance(
                            new TaskInstanceCreate(
                                    String.valueOf(taskConfig.getOrDefault("id", taskName)),
                                    instance.id(),
                                    "task_" + taskName.replace("-", "_").toLowerCase(),
                                    taskName,
                                    String.valueOf(taskConfig.getOrDefault("task_type", "user_task")),
                                    castMap(taskConfig.get("source_item")),
                                    castStringList(taskConfig.get("required_skills")),
                                    ((Number) taskConfig.getOrDefault("estimated_duration_minutes", 60)).intValue(),
                                    priority,
                                    location,
                                    "pending"),
                            tenantId);
            taskIds.add(task.id());
            if (autoAssign) {
                processService.smartAutoAssign(task.id(), tenantId);
            }
        }

        processService.linkTasksToProcess(instance.id(), taskIds, tenantId);

        Map<String, Object> result = new HashMap<>();
        result.put("process_instance_id", instance.id());
        result.put("process_name", processName);
        result.put("execution_mode", "LEGACY_EXTRACTION");
        result.put("status", "in_progress");
        result.put("task_ids", taskIds);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castMapList(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> map) {
                    result.add((Map<String, Object>) map);
                }
            }
            return result;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static List<String> castStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
