package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import java.util.List;
import java.util.Map;

/** Per-rule evaluation view over a task's evidence. */
public record RuleEvaluationContext(
        String taskInstanceId,
        String taskDefinitionId,
        AssignedInventoryDto assignedInventory,
        Map<String, Object> workOrder,
        List<EvidenceContext.PhotoEvidence> photos,
        Map<Integer, Map<String, Object>> evidenceBySlot,
        Map<Integer, Map<String, Object>> metadataByPhotoSlot,
        Integer currentPhotoSlot,
        String currentPhotoId) {

    public Map<String, Object> currentSlotEvidence() {
        if (currentPhotoSlot == null) {
            return Map.of();
        }
        return evidenceBySlot.getOrDefault(currentPhotoSlot, Map.of());
    }

    public Map<String, Object> currentPhotoMetadata() {
        if (currentPhotoSlot == null) {
            return Map.of();
        }
        return metadataByPhotoSlot.getOrDefault(currentPhotoSlot, Map.of());
    }
}
