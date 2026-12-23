package com.wfm.integrated.bpmn;

import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.config.IntegrationProperties;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(
        prefix = "wfm.integration.bpmn",
        name = "engine-type",
        havingValue = "spiff",
        matchIfMissing = true)
public class SpiffBpmnEngineClient implements BpmnEngineClient {

    private static final Logger log = LoggerFactory.getLogger(SpiffBpmnEngineClient.class);

    private final RestClient restClient;

    public SpiffBpmnEngineClient(IntegrationProperties properties, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(properties.bpmn() != null ? properties.bpmn().baseUrl() : "http://localhost:8100").build();
    }

    @Override
    public BpmnStartResponse startProcess(String processId, BpmnStartRequest request) {
        try {
            Map<String, Object> body =
                    restClient
                            .post()
                            .uri("/processes/{processId}/start", processId)
                            .body(request)
                            .retrieve()
                            .body(new ParameterizedTypeReference<>() {});
            if (body == null) {
                return new BpmnStartResponse(null, List.of());
            }
            String executionId =
                    body.get("execution_id") != null ? String.valueOf(body.get("execution_id")) : null;
            return new BpmnStartResponse(executionId, taskList(body.get("tasks")));
        } catch (RestClientException ex) {
            log.warn("BPMN start failed for process {}: {}", processId, ex.getMessage());
            return new BpmnStartResponse(null, List.of());
        }
    }

    @Override
    public BpmnAdvanceResponse completeTask(String bpmnTaskId, BpmnTaskCompleteRequest request) {
        try {
            ResponseEntity<Map<String, Object>> entity =
                    restClient
                            .post()
                            .uri("/tasks/{bpmnTaskId}/complete", bpmnTaskId)
                            .body(request)
                            .retrieve()
                            .toEntity(new ParameterizedTypeReference<>() {});
            Map<String, Object> body = entity.getBody();
            if (body == null) {
                return BpmnAdvanceResponse.empty();
            }
            String executionId =
                    body.get("execution_id") != null ? String.valueOf(body.get("execution_id")) : null;
            boolean completed =
                    Boolean.TRUE.equals(body.get("process_completed"))
                            || "true".equalsIgnoreCase(String.valueOf(body.getOrDefault("process_completed", "")));
            Map<String, Object> variables = mapOrEmpty(body.get("variables"));
            return new BpmnAdvanceResponse(executionId, taskList(body.get("tasks")), variables, completed);
        } catch (RestClientException ex) {
            log.warn("BPMN task complete notify failed for {}: {}", bpmnTaskId, ex.getMessage());
            return BpmnAdvanceResponse.empty();
        }
    }

    @Override
    public BpmnAdvanceResponse correlateMessage(String messageName, BpmnMessageCorrelateRequest request) {
        try {
            ResponseEntity<Map<String, Object>> entity =
                    restClient
                            .post()
                            .uri("/messages/{messageName}/correlate", messageName)
                            .body(request)
                            .retrieve()
                            .toEntity(new ParameterizedTypeReference<>() {});
            Map<String, Object> body = entity.getBody();
            if (body == null) {
                throw new DownstreamServiceException(
                        "BPMN message correlate returned an empty response for " + messageName, 502);
            }
            String executionId =
                    body.get("execution_id") != null ? String.valueOf(body.get("execution_id")) : null;
            boolean completed =
                    Boolean.TRUE.equals(body.get("process_completed"))
                            || "true".equalsIgnoreCase(String.valueOf(body.getOrDefault("process_completed", "")));
            Map<String, Object> variables = mapOrEmpty(body.get("variables"));
            return new BpmnAdvanceResponse(executionId, taskList(body.get("tasks")), variables, completed);
        } catch (RestClientException ex) {
            log.warn("BPMN message correlate failed for {}: {}", messageName, ex.getMessage());
            throw new DownstreamServiceException(
                    "BPMN message correlate failed for " + messageName + ": " + ex.getMessage(), 502);
        }
    }

    @Override
    public void cancelExecution(String executionId, BpmnCancelRequest request) {
        try {
            restClient
                    .post()
                    .uri("/executions/{executionId}/cancel", executionId)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("BPMN cancel failed for execution {}: {}", executionId, ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> taskList(Object raw) {
        if (raw instanceof List<?> list) {
            return (List<Map<String, Object>>) list;
        }
        return Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrEmpty(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }
}
