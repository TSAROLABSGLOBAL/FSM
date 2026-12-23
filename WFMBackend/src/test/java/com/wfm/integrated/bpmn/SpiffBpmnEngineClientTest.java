package com.wfm.integrated.bpmn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.DownstreamServiceException;

import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;
import com.wfm.integrated.config.IntegrationProperties;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class SpiffBpmnEngineClientTest {

    private MockWebServer server;
    private SpiffBpmnEngineClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        IntegrationProperties props =
                new IntegrationProperties(
                        new IntegrationProperties.Bpmn("spiff", server.url("/").toString(), "hybrid"),
                        new IntegrationProperties.Vendor("http://v"),
                        new IntegrationProperties.Order("http://o"),
                        new IntegrationProperties.AutoAssign(12.0, 2, List.of("admin-user-id")),
                        new IntegrationProperties.Ingest("", "X-API-Key"));
        client = new SpiffBpmnEngineClient(props, RestClient.builder());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void startProcess_callsProcessesStart() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody("{\"execution_id\":\"e1\",\"tasks\":[]}")
                        .addHeader("Content-Type", "application/json"));

        var response =
                client.startProcess("fiber", new BpmnStartRequest("i1", Map.of(), "default"));

        assertThat(response.executionId()).isEqualTo("e1");
        RecordedRequest req = server.takeRequest();
        assertThat(req.getPath()).isEqualTo("/processes/fiber/start");
    }

    @Test
    void completeTask_callsTasksComplete() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody(
                                "{\"execution_id\":\"e2\",\"tasks\":[{\"bpmn_task_id\":\"T2\",\"name\":\"Next\"}],\"process_completed\":false}")
                        .addHeader("Content-Type", "application/json"));
        var advance =
                client.completeTask("T1", new BpmnTaskCompleteRequest("i1", Map.of(), "default"));
        assertThat(server.takeRequest().getPath()).isEqualTo("/tasks/T1/complete");
        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0)).containsEntry("bpmn_task_id", "T2");
    }

    @Test
    void cancelExecution_callsExecutionsCancel() throws InterruptedException {
        server.enqueue(new MockResponse().setResponseCode(200));
        client.cancelExecution("e9", new BpmnCancelRequest("reason", "default"));
        assertThat(server.takeRequest().getPath()).isEqualTo("/executions/e9/cancel");
    }

    @Test
    void correlateMessage_callsMessagesCorrelate() throws InterruptedException {
        server.enqueue(
                new MockResponse()
                        .setBody(
                                "{\"execution_id\":\"e3\",\"tasks\":[{\"bpmn_task_id\":\"fiber_acceptance_test\"}],\"process_completed\":false}")
                        .addHeader("Content-Type", "application/json"));
        var advance =
                client.correlateMessage(
                        "externalTestResultReceived",
                        new com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest(
                                "i1", "e3", Map.of("externalResultStatus", "passed"), "default", "fsm"));
        assertThat(server.takeRequest().getPath()).isEqualTo("/messages/externalTestResultReceived/correlate");
        assertThat(advance.tasks()).hasSize(1);
        assertThat(advance.tasks().get(0)).containsEntry("bpmn_task_id", "fiber_acceptance_test");
    }

    @Test
    void correlateMessage_engineFailure_throwsForRetry() {
        server.enqueue(new MockResponse().setResponseCode(503));
        assertThatThrownBy(
                        () ->
                                client.correlateMessage(
                                        "externalTestResultReceived",
                                        new com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest(
                                                "i1", "e3", Map.of(), "default", "fsm")))
                .isInstanceOf(DownstreamServiceException.class);
    }
}
