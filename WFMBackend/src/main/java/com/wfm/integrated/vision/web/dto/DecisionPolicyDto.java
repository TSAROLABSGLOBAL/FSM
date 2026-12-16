package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record DecisionPolicyDto(
        Integer autoApproveThreshold,
        Integer supervisorReviewThreshold,
        Integer rejectThreshold,
        Boolean allowCompletionWithWarnings,
        String taskPassCondition) {

    public int resolvedAutoApproveThreshold() {
        return autoApproveThreshold != null ? autoApproveThreshold : 95;
    }

    public int resolvedSupervisorReviewThreshold() {
        return supervisorReviewThreshold != null ? supervisorReviewThreshold : 80;
    }

    public int resolvedRejectThreshold() {
        return rejectThreshold != null ? rejectThreshold : 0;
    }

    public boolean resolvedAllowCompletionWithWarnings() {
        return allowCompletionWithWarnings == null || allowCompletionWithWarnings;
    }

    public String resolvedTaskPassCondition() {
        return taskPassCondition != null ? taskPassCondition : "ALL_BLOCKING_RULES_PASS";
    }
}
