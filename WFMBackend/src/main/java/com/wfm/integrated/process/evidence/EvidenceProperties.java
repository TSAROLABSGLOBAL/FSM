package com.wfm.integrated.process.evidence;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wfm.fsm.evidence")
public record EvidenceProperties(
        @DefaultValue("false") boolean validationEnabled,
        List<String> requiredActivityTypes,
        @DefaultValue("false") boolean requirePhotos,
        @DefaultValue("true") boolean requireSerials,
        @DefaultValue("false") boolean requireMaterials,
        @DefaultValue("false") boolean requireTestResults,
        @DefaultValue("true") boolean requireCustomerAck) {

    public EvidenceProperties {
        requiredActivityTypes =
                requiredActivityTypes == null ? List.of() : List.copyOf(requiredActivityTypes);
    }

    /** True when validation should run for this activity/task type. */
    public boolean requiresValidationFor(String activityType) {
        if (!validationEnabled) {
            return false;
        }
        if (requiredActivityTypes.isEmpty()) {
            return true;
        }
        if (activityType == null || activityType.isBlank()) {
            return false;
        }
        String normalized = activityType.trim().toLowerCase();
        return requiredActivityTypes.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase())
                .anyMatch(normalized::equals);
    }
}
