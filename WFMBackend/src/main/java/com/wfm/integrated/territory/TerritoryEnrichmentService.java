package com.wfm.integrated.territory;

import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Resolves WFM territory from site geo and stores it on the order payload for CRM callbacks and
 * planning notify.
 */
@Service
public class TerritoryEnrichmentService {

    public static final String TERRITORY_PAYLOAD_KEY = "territory";

    private final TerritoryResolutionService territoryResolutionService;
    private final OrderRepository orderRepository;

    public TerritoryEnrichmentService(
            TerritoryResolutionService territoryResolutionService, OrderRepository orderRepository) {
        this.territoryResolutionService = territoryResolutionService;
        this.orderRepository = orderRepository;
    }

    /** Mutates {@code order.payload.territory} when geo is available and not already set. */
    public Optional<ResolvedTerritory> enrichOrder(OrderDocument order) {
        if (order == null) {
            return Optional.empty();
        }
        Optional<ResolvedTerritory> existing = territoryFromOrder(order);
        if (existing.isPresent()) {
            return existing;
        }
        Optional<TerritoryLocationExtractor.GeoPoint> point = TerritoryLocationExtractor.fromOrder(order);
        if (point.isEmpty()) {
            return Optional.empty();
        }
        Optional<ResolvedTerritory> resolved =
                territoryResolutionService.resolve(
                        order.getTenantId(), point.get().lat(), point.get().lng());
        if (resolved.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> payload =
                order.getPayload() != null ? new HashMap<>(order.getPayload()) : new HashMap<>();
        payload.put(TERRITORY_PAYLOAD_KEY, resolved.get().toMap());
        order.setPayload(payload);
        return resolved;
    }

    public Optional<ResolvedTerritory> resolveForTask(TaskInstanceDocument task) {
        if (task == null || task.getOrderId() == null || task.getOrderId().isBlank()) {
            return Optional.empty();
        }
        OrderDocument order = orderRepository.findById(task.getOrderId()).orElse(null);
        if (order != null) {
            Optional<ResolvedTerritory> fromOrder = territoryFromOrder(order);
            if (fromOrder.isPresent()) {
                return fromOrder;
            }
            Optional<ResolvedTerritory> enriched = enrichOrder(order);
            if (enriched.isPresent()) {
                orderRepository.save(order);
                return enriched;
            }
        }
        Optional<TerritoryLocationExtractor.GeoPoint> point =
                TerritoryLocationExtractor.fromTask(task, order);
        if (point.isEmpty()) {
            return Optional.empty();
        }
        return territoryResolutionService.resolve(
                task.getTenantId(), point.get().lat(), point.get().lng());
    }

    public static Optional<ResolvedTerritory> territoryFromOrder(OrderDocument order) {
        if (order == null || order.getPayload() == null) {
            return Optional.empty();
        }
        Object territory = order.getPayload().get(TERRITORY_PAYLOAD_KEY);
        if (!(territory instanceof Map<?, ?> map)) {
            return Optional.empty();
        }
        ResolvedTerritory resolved = ResolvedTerritory.fromMap(cast(map));
        return resolved.isEmpty() ? Optional.empty() : Optional.of(resolved);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        Map<String, Object> out = new HashMap<>();
        map.forEach((k, v) -> out.put(String.valueOf(k), v));
        return out;
    }
}
