package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SlotEvaluationDto(
        int photoSlot,
        String photoType,
        String label,
        int uploadedPhotos,
        int minPhotos,
        boolean complete,
        boolean pass,
        List<EvaluatedRuleDto> rules) {}
