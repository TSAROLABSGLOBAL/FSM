package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class EvidencePathResolver {

    private static final Pattern SLOT_EVIDENCE = Pattern.compile("^evidence\\.bySlot\\.(\\d+)\\.(.+)$");
    private static final Pattern INVENTORY_INDEX = Pattern.compile("^inventory\\.assignedResources\\[(\\d+)\\]\\.(.+)$");
    private static final Pattern NESTED_FIELD = Pattern.compile("^([^.]+)\\.(.+)$");

    public Object resolve(String path, RuleEvaluationContext context) {
        if (path == null || path.isBlank()) {
            return null;
        }
        if ("photos".equals(path)) {
            return context.photos();
        }
        Matcher slotEvidence = SLOT_EVIDENCE.matcher(path);
        if (slotEvidence.matches()) {
            int slot = Integer.parseInt(slotEvidence.group(1));
            String field = slotEvidence.group(2);
            return nestedValue(context.evidenceBySlot().getOrDefault(slot, Map.of()), field);
        }
        if (path.startsWith("evidence.")) {
            String field = path.substring("evidence.".length());
            return nestedValue(context.currentSlotEvidence(), field);
        }
        if (path.startsWith("inventory.")) {
            return resolveInventory(path, context.assignedInventory());
        }
        if (path.startsWith("metadata.")) {
            String field = path.substring("metadata.".length());
            return nestedValue(context.currentPhotoMetadata(), field);
        }
        if (path.startsWith("workOrder.")) {
            String field = path.substring("workOrder.".length());
            return nestedValue(context.workOrder(), field);
        }
        return null;
    }

    private Object resolveInventory(String path, AssignedInventoryDto inventory) {
        if (inventory == null) {
            return null;
        }
        Matcher indexed = INVENTORY_INDEX.matcher(path);
        if (indexed.matches()) {
            int index = Integer.parseInt(indexed.group(1));
            String field = indexed.group(2);
            List<Map<String, Object>> resources = inventory.assignedResources();
            if (resources == null || index >= resources.size()) {
                return null;
            }
            return nestedValue(resources.get(index), field);
        }
        if ("inventory.assignedResources".equals(path)) {
            return inventory.assignedResources();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Object nestedValue(Map<String, Object> source, String fieldPath) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        Object current = source;
        for (String segment : fieldPath.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(segment);
            if (current == null) {
                return null;
            }
        }
        return current;
    }
}
