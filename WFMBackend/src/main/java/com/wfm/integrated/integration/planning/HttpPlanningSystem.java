package com.wfm.integrated.integration.planning;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Generic HTTP planning notify — posts a JSON planning request to {@code notify-url}.
 * Callback contract is handled separately via {@code /integration/planner/plan-ready}.
 *
 * <p>Uses HTTP/1.1 explicitly — WireMock and some gateways cancel HTTP/2 streams ({@code
 * RST_STREAM}).
 */
public class HttpPlanningSystem implements PlanningSystem {

    private static final Logger log = LoggerFactory.getLogger(HttpPlanningSystem.class);

    private final String notifyUrl;
    private final String emailSubjectTemplate;
    private final String callbackPath;
    private final RestClient restClient;

    public HttpPlanningSystem(
            String notifyUrl, String emailSubjectTemplate, String callbackPath, RestClient.Builder builder) {
        this.notifyUrl = notifyUrl;
        this.emailSubjectTemplate =
                emailSubjectTemplate != null && !emailSubjectTemplate.isBlank()
                        ? emailSubjectTemplate
                        : "WFM Planning Request — {workOrderId}/{taskId}";
        this.callbackPath =
                callbackPath != null && !callbackPath.isBlank()
                        ? callbackPath
                        : "/integration/planner/plan-ready";
        HttpClient jdkClient =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(10))
                        .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(jdkClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = builder.requestFactory(requestFactory).build();
    }

    @Override
    public void notifyPlanningRequired(PlanningRequest request) {
        if (notifyUrl == null || notifyUrl.isBlank()) {
            log.warn("Planning HTTP notify-url not configured; skipping task {}", request.taskId());
            return;
        }
        Map<String, Object> body = toPayload(request);
        try {
            restClient
                    .post()
                    .uri(notifyUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(
                            h -> {
                                if (request.correlationId() != null && !request.correlationId().isBlank()) {
                                    h.set("X-Correlation-Id", request.correlationId());
                                }
                            })
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info(
                    "Planning notify sent for task {} workOrder {} → {}",
                    request.taskId(),
                    request.workOrderId(),
                    notifyUrl);
        } catch (RestClientException ex) {
            log.error(
                    "Planning notify failed for task {}: {}",
                    request.taskId(),
                    ex.getMessage());
            throw ex;
        }
    }

    protected Map<String, Object> toPayload(PlanningRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", "planningRequired");
        body.put(
                "emailSubject",
                renderSubject(emailSubjectTemplate, request.workOrderId(), request.taskId()));
        body.put("workOrderId", request.workOrderId());
        body.put("taskId", request.taskId());
        body.put("tenantId", request.tenantId());
        body.put("activityType", request.activityType());
        body.put("priority", request.priority());
        body.put("targetDate", request.targetDate() != null ? request.targetDate().toString() : null);
        body.put("siteAddress", request.siteAddress());
        body.put("siteLocation", request.siteLocation() != null ? request.siteLocation() : Map.of());
        body.put(
                "attachmentRefs",
                request.attachmentRefs() != null ? request.attachmentRefs() : List.of());
        body.put("correlationId", request.correlationId());
        body.put("callbackPath", callbackPath);
        if (request.notifyEmailRecipients() != null && !request.notifyEmailRecipients().isEmpty()) {
            body.put("emailRecipients", request.notifyEmailRecipients());
        }
        if (request.territory() != null && !request.territory().isEmpty()) {
            body.put("territory", request.territory());
        }
        if (request.regionCode() != null && !request.regionCode().isBlank()) {
            body.put("regionCode", request.regionCode());
        }
        return body;
    }

    static String renderSubject(String template, String workOrderId, String taskId) {
        String t =
                template != null && !template.isBlank()
                        ? template
                        : "WFM Planning Request — {workOrderId}/{taskId}";
        return t.replace("{workOrderId}", workOrderId != null ? workOrderId : "")
                .replace("{taskId}", taskId != null ? taskId : "");
    }
}
