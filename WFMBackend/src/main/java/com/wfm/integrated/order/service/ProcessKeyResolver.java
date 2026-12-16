package com.wfm.integrated.order.service;

import com.wfm.integrated.order.domain.ProcessRoutingRule;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Resolves the BPMN {@code process_key} for an incoming order payload using
 * {@link ProcessRoutingRule} rows. Shared by API order create and CRM/ingest so both
 * paths start the same BPMN process.
 */
@Service
public class ProcessKeyResolver {

    private final ProcessRoutingRuleService routingRuleService;

    public ProcessKeyResolver(ProcessRoutingRuleService routingRuleService) {
        this.routingRuleService = routingRuleService;
    }

    public Optional<String> resolveFromPayload(Map<String, Object> payload) {
        Map<String, String> details = extractServiceDetails(payload);
        String subtype = details.getOrDefault("service_subtype", "").toLowerCase(Locale.ROOT);
        String serviceType = details.getOrDefault("service_type", "").toLowerCase(Locale.ROOT);
        String category = details.getOrDefault("category", "").toLowerCase(Locale.ROOT);
        for (ProcessRoutingRule rule : routingRuleService.findAllEnabled()) {
            Set<String> cats = toLowerSet(rule.getCategories());
            Set<String> types = toLowerSet(rule.getServiceTypes());
            Set<String> subs = toLowerSet(rule.getSubtypes());
            boolean categoryOk = !category.isBlank() && cats.contains(category);
            boolean typeOk = !serviceType.isBlank() && types.contains(serviceType);
            if (!categoryOk && !typeOk) {
                continue;
            }
            if (subtype.isBlank() || subs.contains(subtype)) {
                return Optional.of(processKeyOf(rule));
            }
        }
        return Optional.empty();
    }

    /**
     * Normalizes an extraction-rules process id (e.g. {@code FiberFeasibility}) into a
     * BPMN process key when routing did not match.
     */
    public String normalizeIdentifiedProcessId(String processId) {
        if (processId == null || processId.isBlank()) {
            return null;
        }
        String normalized =
                processId.trim().replace(':', '_').replace('-', '_').replace(' ', '_');
        String lower = normalized.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "fiberfeasibility",
                    "fiber_feasibility",
                    "fiber_feasibility_check" -> "fsm_activity_routed";
            case "broadbandinstallation",
                    "broadband_installation",
                    "fiberinstallation",
                    "fiber_installation",
                    "fiber_install",
                    "fiber_install_full",
                    "fiber_install_lite",
                    "maintenance",
                    "fiber_maintenance" -> "fsm_activity_routed";
            // Kept for unit tests / manual BPMN upload; not seeded in the catalogue.
            case "ontcpefailure",
                    "equipmentfault",
                    "equipment_fault",
                    "equipment_replacement",
                    "fiber_equipment_replacement" -> "fiber_equipment_replacement";
            default -> lower;
        };
    }

    public String processKeyOf(ProcessRoutingRule rule) {
        if (rule.getProcessKey() != null && !rule.getProcessKey().isBlank()) {
            return rule.getProcessKey().trim();
        }
        String orderType = rule.getOrderType();
        if (orderType == null || orderType.isBlank()) {
            return null;
        }
        return orderType.replace(':', '_');
    }

    @SuppressWarnings("unchecked")
    public Map<String, String> extractServiceDetails(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return Map.of("category", "", "service_type", "", "service_subtype", "");
        }

        Map<String, Object> service = Map.of();

        Object sfr = payload.get("ServiceFeasibilityRequest");
        if (sfr instanceof Map<?, ?> sfrMap) {
            Object item = ((Map<String, Object>) sfrMap).getOrDefault("serviceOrderItem", Map.of());
            if (item instanceof Map<?, ?> itemMap) {
                Object inner = ((Map<String, Object>) itemMap).getOrDefault("item", Map.of());
                if (inner instanceof Map<?, ?> innerMap) {
                    Object svc = ((Map<String, Object>) innerMap).get("service");
                    if (svc instanceof Map<?, ?> svcMap) {
                        service = (Map<String, Object>) svcMap;
                    }
                }
            }
        }

        if (service.isEmpty()) {
            service = firstServiceFromOrderItems(payload);
        }

        if (service.isEmpty() && payload.get("service") instanceof Map<?, ?> svc) {
            service = (Map<String, Object>) svc;
        }

        if (!service.isEmpty()) {
            return Map.of(
                    "category",
                    String.valueOf(
                            service.getOrDefault(
                                    "category",
                                    payload.getOrDefault("category", ""))),
                    "service_type",
                    String.valueOf(
                            service.getOrDefault(
                                    "serviceType", service.getOrDefault("service_type", ""))),
                    "service_subtype",
                    String.valueOf(
                            service.getOrDefault(
                                    "serviceSubtype", service.getOrDefault("service_subtype", ""))));
        }

        return Map.of(
                "category", String.valueOf(payload.getOrDefault("category", "")),
                "service_type",
                String.valueOf(payload.getOrDefault("serviceType", payload.getOrDefault("service_type", ""))),
                "service_subtype",
                String.valueOf(
                        payload.getOrDefault("serviceSubtype", payload.getOrDefault("service_subtype", ""))));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstServiceFromOrderItems(Map<String, Object> payload) {
        Object itemsObj = payload.get("serviceOrderItem");
        if (!(itemsObj instanceof List<?> items) || items.isEmpty()) {
            return Map.of();
        }
        Object first = items.get(0);
        if (!(first instanceof Map<?, ?> item)) {
            return Map.of();
        }
        Object service = ((Map<String, Object>) item).get("service");
        if (service instanceof Map<?, ?> serviceMap) {
            Map<String, Object> copied = new HashMap<>();
            serviceMap.forEach((k, v) -> copied.put(String.valueOf(k), v));
            return copied;
        }
        return Map.of();
    }

    private static Set<String> toLowerSet(String[] values) {
        if (values == null || values.length == 0) {
            return Set.of();
        }
        return Set.of(values).stream()
                .map(v -> v == null ? "" : v.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }
}
