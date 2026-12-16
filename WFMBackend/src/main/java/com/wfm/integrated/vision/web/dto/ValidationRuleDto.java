package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ValidationRuleDto(
        String ruleId,
        String name,
        String scope,
        String engine,
        boolean requiresAi,
        boolean enabledInM1,
        Integer photoSlot,
        String photoType,
        String severity,
        String failMessage,
        Map<String, Object> expression,
        Double minimumConfidence,
        Map<String, String> decisionMessages) {

    /** Prefer {@code failMessage}, then {@code decisionMessages.fail}. */
    public String resolvedFailMessage() {
        if (failMessage != null && !failMessage.isBlank()) {
            return failMessage;
        }
        if (decisionMessages != null) {
            String fail = decisionMessages.get("fail");
            if (fail != null && !fail.isBlank()) {
                return fail;
            }
        }
        return name != null && !name.isBlank() ? name + " failed." : "Photo validation failed.";
    }
}
