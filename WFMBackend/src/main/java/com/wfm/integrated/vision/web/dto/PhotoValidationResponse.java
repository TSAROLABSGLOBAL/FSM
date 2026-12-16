package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PhotoValidationResponse(
        String photoId,
        String taskInstanceId,
        int photoSlot,
        String photoType,
        boolean pass,
        boolean supported,
        String message,
        String extractedValue,
        String expectedValue,
        String providerId,
        Map<String, Object> facts,
        List<EvaluatedRuleDto> evaluatedRules,
        DecisionReportDto decisionReport,
        boolean requiresSupervisorReview,
        Integer confidenceScore) {}
