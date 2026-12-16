package com.wfm.integrated.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pluggable planning-system integration. Default {@code provider=noop} skips external planning.
 * Set {@code enabled-activity-types} to opt activity types into planning (empty = never require).
 * Set {@code notify-email-recipients} (or env {@code WFM_PLANNING_NOTIFY_EMAIL}) for default planner
 * email routing. Optional {@code territory-notify-emails} maps region/state/branch → planner inbox.
 */
@ConfigurationProperties(prefix = "wfm.integration.planning")
public record PlanningIntegrationProperties(
        @DefaultValue("noop") String provider,
        @DefaultValue List<String> enabledActivityTypes,
        @DefaultValue List<String> notifyEmailRecipients,
        /** Keys: regionCode (US-IL), stateCode (IL), or branchCode (CHI-SOUTH). */
        @DefaultValue Map<String, String> territoryNotifyEmails,
        @DefaultValue Http http,
        @DefaultValue("true") boolean autoAdvanceOnApprovedDocument,
        @DefaultValue SharepointIngest sharepointIngest) {

    public record Http(
            String notifyUrl,
            @DefaultValue("/integration/planner/plan-ready") String callbackPath,
            @DefaultValue("WFM Planning Request — {workOrderId}/{taskId}") String emailSubjectTemplate) {}

    public record SharepointIngest(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("30000") long pollIntervalMs) {}

    public boolean isNoOp() {
        return provider == null || provider.isBlank() || "noop".equalsIgnoreCase(provider.trim());
    }

    public boolean isHttp() {
        return "http".equalsIgnoreCase(normalizeProvider());
    }

    public String normalizeProvider() {
        return provider == null ? "noop" : provider.trim().toLowerCase(Locale.ROOT);
    }

    public boolean requiresPlanning(String activityType) {
        if (isNoOp()) {
            return false;
        }
        return isPlanningActivityType(activityType);
    }

    /** Whether this activity type is a planning step (independent of provider noop/http). */
    public boolean isPlanningActivityType(String activityType) {
        if (enabledActivityTypes == null || enabledActivityTypes.isEmpty()) {
            return false;
        }
        if (activityType == null || activityType.isBlank()) {
            return false;
        }
        Set<String> enabled =
                enabledActivityTypes.stream()
                        .filter(s -> s != null && !s.isBlank())
                        .map(s -> s.trim().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        return enabled.contains(activityType.trim().toUpperCase(Locale.ROOT));
    }

    public boolean autoAdvanceEnabled() {
        return autoAdvanceOnApprovedDocument;
    }

    public boolean sharepointIngestEnabled() {
        return sharepointIngest != null && sharepointIngest.enabled();
    }

    public long sharepointPollIntervalMs() {
        return sharepointIngest != null && sharepointIngest.pollIntervalMs() > 0
                ? sharepointIngest.pollIntervalMs()
                : 30_000L;
    }

    public List<String> resolvedNotifyEmailRecipients() {
        if (notifyEmailRecipients == null || notifyEmailRecipients.isEmpty()) {
            return List.of();
        }
        return notifyEmailRecipients.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    /**
     * Territory-aware planner inbox: try regionCode → stateCode → branchCode, then global default.
     */
    public List<String> resolveNotifyEmailRecipients(
            String regionCode, String stateCode, String branchCode) {
        Map<String, String> map = normalizedTerritoryEmailMap();
        for (String key : List.of(regionCode, stateCode, branchCode)) {
            if (key == null || key.isBlank()) {
                continue;
            }
            String email = map.get(key.trim().toUpperCase(Locale.ROOT));
            if (email != null && !email.isBlank()) {
                return List.of(email.trim());
            }
        }
        return resolvedNotifyEmailRecipients();
    }

    private Map<String, String> normalizedTerritoryEmailMap() {
        if (territoryNotifyEmails == null || territoryNotifyEmails.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        territoryNotifyEmails.forEach(
                (k, v) -> {
                    if (k != null && !k.isBlank() && v != null && !v.isBlank()) {
                        out.put(k.trim().toUpperCase(Locale.ROOT), v.trim());
                    }
                });
        return out;
    }

    public String resolveNotifyUrl() {
        return http != null ? http.notifyUrl() : null;
    }

    public String resolveEmailSubjectTemplate() {
        if (http != null
                && http.emailSubjectTemplate() != null
                && !http.emailSubjectTemplate().isBlank()) {
            return http.emailSubjectTemplate();
        }
        return "WFM Planning Request — {workOrderId}/{taskId}";
    }

    public String resolveCallbackPath() {
        if (http != null && http.callbackPath() != null && !http.callbackPath().isBlank()) {
            return http.callbackPath();
        }
        return "/integration/planner/plan-ready";
    }
}
