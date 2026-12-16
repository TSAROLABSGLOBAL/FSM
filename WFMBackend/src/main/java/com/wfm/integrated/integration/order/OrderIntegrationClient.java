package com.wfm.integrated.integration.order;

import com.wfm.integrated.integration.crm.CrmStatusSyncService;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.territory.TerritoryLocationExtractor;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** In-process order status updates (avoids OrderService ↔ ProcessService cycle). */
@Component
public class OrderIntegrationClient {

    private static final Logger log = LoggerFactory.getLogger(OrderIntegrationClient.class);

    private final OrderRepository orderRepository;
    private final CrmStatusSyncService crmStatusSyncService;

    public OrderIntegrationClient(
            OrderRepository orderRepository, CrmStatusSyncService crmStatusSyncService) {
        this.orderRepository = orderRepository;
        this.crmStatusSyncService = crmStatusSyncService;
    }

    public void updateOrderStatus(String orderId, String status) {
        try {
            orderRepository
                    .findById(orderId)
                    .ifPresent(
                            doc -> {
                                doc.setStatus(status);
                                doc.setUpdatedAt(Instant.now());
                                orderRepository.save(doc);
                                crmStatusSyncService.onOrderStatusChanged(orderId, status);
                            });
        } catch (RuntimeException ex) {
            log.warn("Order status update failed for {}: {}", orderId, ex.getMessage());
        }
    }

    /** Service location from order payload (lat/lng), when present. */
    public Optional<Map<String, Object>> findOrderLocation(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        return orderRepository
                .findById(orderId)
                .flatMap(TerritoryLocationExtractor::fromOrder)
                .map(
                        geo -> {
                            Map<String, Object> loc = new LinkedHashMap<>();
                            loc.put("lat", geo.lat());
                            loc.put("lng", geo.lng());
                            return loc;
                        });
    }

    public Optional<OrderDocument> findOrder(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        return orderRepository.findById(orderId);
    }

    /**
     * Keep denormalized {@code orders.process_instances} (and task counts) in sync with live
     * process/task rows so the admin Orders nested table reflects completions without a manual
     * details refresh.
     */
    public void syncEmbeddedProcessSnapshot(
            String orderId,
            List<Map<String, Object>> processMaps,
            int totalTasks,
            int completedTasks,
            boolean blockCompletion) {
        if (orderId == null || orderId.isBlank()) {
            return;
        }
        try {
            orderRepository
                    .findById(orderId)
                    .ifPresent(
                            doc -> {
                                doc.setProcessInstances(
                                        processMaps != null ? new ArrayList<>(processMaps) : List.of());
                                doc.setTotalTasks(totalTasks);
                                doc.setCompletedTasks(completedTasks);
                                String status = normalize(doc.getStatus());
                                if (!Set.of("completed", "cancelled", "failed").contains(status)
                                        && totalTasks > 0
                                        && completedTasks > 0
                                        && completedTasks < totalTasks) {
                                    doc.setStatus("in_progress");
                                } else if (!blockCompletion && totalTasks > 0 && completedTasks >= totalTasks) {
                                    doc.setStatus("completed");
                                }
                                doc.setUpdatedAt(Instant.now());
                                orderRepository.save(doc);
                            });
        } catch (RuntimeException ex) {
            log.warn("Order embedded process sync failed for {}: {}", orderId, ex.getMessage());
        }
    }

    private static String normalize(String status) {
        return status == null ? "" : status.trim().toLowerCase();
    }
}
