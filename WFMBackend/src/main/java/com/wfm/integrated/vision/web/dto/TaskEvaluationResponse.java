package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaskEvaluationResponse(
        String taskInstanceId,
        String taskDefinitionId,
        String taskName,
        boolean pass,
        boolean canComplete,
        String message,
        List<SlotEvaluationDto> slots,
        List<EvaluatedRuleDto> taskRules,
        DecisionReportDto decisionReport,
        boolean requiresSupervisorReview,
        Integer confidenceScore,
        String providerId) {}
