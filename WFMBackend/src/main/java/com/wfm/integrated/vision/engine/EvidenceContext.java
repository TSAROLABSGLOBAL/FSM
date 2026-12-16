package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.AssignedInventoryDto;
import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** All evidence produced for a task — every RuleEngine reads from this context. */
public record EvidenceContext(
        String taskInstanceId,
        String taskDefinitionId,
        String processId,
        AssignedInventoryDto assignedInventory,
        List<PhotoEvidence> photos,
        Map<Integer, Map<String, Object>> metadataByPhotoSlot,
        Map<Integer, Map<String, Object>> ocrByPhotoSlot,
        Map<Integer, Map<String, Object>> visionByPhotoSlot,
        Set<String> contentHashes,
        Map<Integer, Map<String, Object>> evidenceBySlot,
        Map<String, Object> workOrder) {

    public record PhotoEvidence(
            String photoId,
            int photoSlot,
            String photoType,
            String contentHash,
            Map<String, Object> metadata,
            Map<String, Object> analysis) {}
}
