package com.wfm.integrated.bpmn;

import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.config.IntegrationProperties;
import com.wfm.integrated.testsupport.MockGateway;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

/**
 * Validates SpiffBpmnEngineClient against the shared mock gateway stubs in {@code mocks/mappings/bpmn/}.
 * No Spring context needed — exercises the real RestClient against WireMock.
 *
 * <p>To add a new BPMN scenario: drop a JSON file in {@code mocks/mappings/bpmn/} and add a test
 * method here. No Java changes required in the stub layer.
 */
class SpiffBpmnEngineClientGatewayTest {

    @RegisterExtension
    static final WireMockExtension WM = MockGateway.extension();

    private SpiffBpmnEngineClient client;

    @BeforeEach
    void setUp() {
        IntegrationProperties props = new IntegrationProperties(
                new IntegrationProperties.Bpmn("spiff", WM.baseUrl(), "hybrid"),
                new IntegrationProperties.Vendor(""),
                new IntegrationProperties.Order(""),
                new IntegrationProperties.AutoAssign(12.0, 2, List.of("admin-user-id")),
                new IntegrationProperties.Ingest("", "X-API-Key"));
        client = new SpiffBpmnEngineClient(props, RestClient.builder());
    }

    @Test
    void startProcess_gatewayStub_returnsExecutionId() {
        BpmnStartResponse response = client.startProcess(
                "FiberFeasibility",
                new BpmnStartRequest("proc-1", Map.of("orderId", "test-order"), "default"));

        assertThat(response.executionId()).isEqualTo("exec-mock-1");
        assertThat(response.tasks()).hasSize(1);
        assertThat(response.tasks().get(0)).containsEntry("id", "task-mock-1");
    }

    @Test
    void startProcess_gatewayStub_postsToCorrectUrlPath() {
        client.startProcess(
                "WirelessProvisioning",
                new BpmnStartRequest("proc-2", Map.of(), "default"));

        WM.verify(postRequestedFor(urlPathMatching("/processes/WirelessProvisioning/start")));
    }

    @Test
    void completeTask_gatewayStub_sendsRequest() {
        client.completeTask(
                "task-42",
                new BpmnTaskCompleteRequest("proc-1", Map.of("result", "done"), "default"));

        WM.verify(postRequestedFor(urlPathMatching("/tasks/task-42/complete")));
    }

    @Test
    void cancelExecution_gatewayStub_sendsRequest() {
        client.cancelExecution(
                "exec-99",
                new BpmnCancelRequest("order cancelled", "default"));

        WM.verify(postRequestedFor(urlPathMatching("/executions/exec-99/cancel")));
    }
}
