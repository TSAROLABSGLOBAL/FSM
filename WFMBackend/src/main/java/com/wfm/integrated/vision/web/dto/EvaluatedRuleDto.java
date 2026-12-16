package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EvaluatedRuleDto(
        String ruleId,
        String name,
        String engine,
        Integer photoSlot,
        String photoType,
        boolean pass,
        String outcome,
        String severity,
        Double confidence,
        String message,
        String decisionMessage,
        String expectedValue,
        String actualValue) {}
