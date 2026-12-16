package com.wfm.integrated.vision.service;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class WorkOrderContextService {

    private final OrderRepository orderRepository;

    public WorkOrderContextService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public Map<String, Object> buildForTask(TaskInstanceDocument task) {
        Map<String, Object> workOrder = new LinkedHashMap<>();
        OrderDocument order = resolveOrder(task).orElse(null);

        if (task.getOrderId() != null && !task.getOrderId().isBlank()) {
            workOrder.put("orderId", task.getOrderId());
        }
        if (order != null) {
            if (order.getExternalId() != null) {
                workOrder.put("externalId", order.getExternalId());
            }
            if (order.getCustomerId() != null) {
                workOrder.put("customerId", order.getCustomerId());
            }
            if (order.getStatus() != null) {
                workOrder.put("status", order.getStatus());
            }
        }

        if (task.getProcessDefinitionKey() != null && !task.getProcessDefinitionKey().isBlank()) {
            workOrder.put("processId", task.getProcessDefinitionKey());
        }

        Map<String, Object> location = resolveLocation(task, order);
        if (!location.isEmpty()) {
            workOrder.put("location", location);
        }

        Map<String, Object> scheduledWindow = buildScheduledWindow(task, order);
        if (!scheduledWindow.isEmpty()) {
            workOrder.put("scheduledWindow", scheduledWindow);
        }

        if (workOrder.isEmpty()) {
            return Map.of();
        }
        return workOrder;
    }

    private Optional<OrderDocument> resolveOrder(TaskInstanceDocument task) {
        if (task.getOrderId() == null || task.getOrderId().isBlank()) {
            return Optional.empty();
        }
        return orderRepository.findById(task.getOrderId());
    }

    private Map<String, Object> resolveLocation(TaskInstanceDocument task, OrderDocument order) {
        Map<String, Object> fromTask = normalizeLocation(task.getLocation());
        if (!fromTask.isEmpty()) {
            return fromTask;
        }

        Object inputLocation =
                task.getInputData() != null ? task.getInputData().get("location") : null;
        if (inputLocation instanceof Map<?, ?> map) {
            Map<String, Object> converted = new LinkedHashMap<>();
            map.forEach((key, value) -> converted.put(String.valueOf(key), value));
            Map<String, Object> normalized = normalizeLocation(converted);
            if (!normalized.isEmpty()) {
                return normalized;
            }
        }

        if (order != null && order.getPayload() != null) {
            Map<String, Object> fromPayload = extractLocationFromPayload(order.getPayload());
            if (!fromPayload.isEmpty()) {
                return fromPayload;
            }
        }

        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractLocationFromPayload(Map<String, Object> payload) {
        Object serviceOrderItem = payload.get("serviceOrderItem");
        if (!(serviceOrderItem instanceof Map<?, ?> itemMap)) {
            return Map.of();
        }
        Object item = itemMap.get("item");
        if (!(item instanceof Map<?, ?> itemNode)) {
            return Map.of();
        }
        Object service = itemNode.get("service");
        if (!(service instanceof Map<?, ?> serviceMap)) {
            return Map.of();
        }
        Object place = serviceMap.get("place");
        if (!(place instanceof Map<?, ?> placeMap)) {
            return Map.of();
        }
        Object placeItem = placeMap.get("item");
        if (!(placeItem instanceof Map<?, ?> placeItemMap)) {
            return Map.of();
        }
        Object geographicLocation = placeItemMap.get("geographicLocation");
        if (!(geographicLocation instanceof Map<?, ?> geoMap)) {
            return Map.of();
        }
        for (Object site : geoMap.values()) {
            if (site instanceof Map<?, ?> siteMap) {
                Map<String, Object> converted = new LinkedHashMap<>();
                siteMap.forEach((key, value) -> converted.put(String.valueOf(key), value));
                Map<String, Object> normalized = normalizeLocation(converted);
                if (!normalized.isEmpty()) {
                    return normalized;
                }
            }
        }
        return Map.of();
    }

    private Map<String, Object> buildScheduledWindow(TaskInstanceDocument task, OrderDocument order) {
        if (task.getScheduledStart() != null && task.getScheduledEnd() != null) {
            return Map.of(
                    "start", task.getScheduledStart().toString(),
                    "end", task.getScheduledEnd().toString());
        }

        Instant start = order != null && order.getCreatedAt() != null
                ? order.getCreatedAt()
                : Instant.parse("2020-01-01T00:00:00Z");
        Instant end = task.getScheduledEnd() != null
                ? task.getScheduledEnd()
                : (order != null && order.getUpdatedAt() != null
                        ? order.getUpdatedAt().plus(Duration.ofDays(30))
                        : Instant.parse("2030-12-31T23:59:59Z"));
        if (!end.isAfter(start)) {
            end = start.plus(Duration.ofDays(30));
        }
        return Map.of("start", start.toString(), "end", end.toString());
    }

    private static Map<String, Object> normalizeLocation(Map<String, Object> location) {
        if (location == null || location.isEmpty()) {
            return Map.of();
        }
        Double latitude = asDouble(location.get("latitude"));
        if (latitude == null) {
            latitude = asDouble(location.get("lat"));
        }
        Double longitude = asDouble(location.get("longitude"));
        if (longitude == null) {
            longitude = asDouble(location.get("lng"));
        }
        if (latitude == null || longitude == null) {
            return Map.of();
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("latitude", latitude);
        normalized.put("longitude", longitude);
        return normalized;
    }

    private static Double asDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
