package com.wfm.integrated.integration.testresult.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.testresult.ExternalTestResultService;
import com.wfm.integrated.integration.testresult.TestResultReferenceException;
import com.wfm.integrated.integration.testresult.TestResultValidationException;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultEvent;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultResponse;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = ExternalTestResultController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class, ExternalTestResultExceptionHandler.class})
class ExternalTestResultControllerTest {

    private static final String URL = "/integration/test-results";
    private static final String RESULT_ID = "6762b3a1d4e5f60718293a4b";
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-17T14:33:10.512Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ExternalTestResultService service;

    private ObjectNode validBody() {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("externalResultId", "OTDR-1");
        body.put("sourceSystem", "EXFO-TestCloud");
        body.put("workOrderId", "wo-1");
        body.put("taskId", "task-1");
        body.put("testType", "OTDR");
        body.put("status", "passed");
        body.put("measuredAt", Instant.now().minus(1, ChronoUnit.HOURS).toString());
        ObjectNode measurement = body.putArray("results").addObject();
        measurement.put("name", "spliceLoss");
        measurement.put("value", 0.12);
        measurement.put("unit", "dB");
        measurement.put("status", "passed");
        body.putObject("device").put("model", "FTB-4-PRO").put("serialNumber", "SN-1");
        body.putObject("document").put("fileName", "trace.sor").put("url", "https://example.com/trace.sor");
        body.putObject("attributes").put("wavelengthNm", 1550);
        return body;
    }

    private static TestResultAcknowledgement ack(LinkStatus linkStatus, String correlationId, String key) {
        return new TestResultAcknowledgement(
                RESULT_ID, "OTDR-1", "EXFO-TestCloud", "wo-1", null, "task-1", "fiber_acceptance_test", "otdr",
                linkStatus, RECEIVED_AT, correlationId, key, "message", "attached");
    }

    private static TestResultResponse response(List<TestResultEvent> history) {
        return new TestResultResponse(
                RESULT_ID, "OTDR-1", "EXFO-TestCloud", "wo-1", "OSM-1", "task-1", "OTDR", "fiber_acceptance_test",
                "otdr", "passed",
                LinkStatus.LINKED, RECEIVED_AT.minusSeconds(60), RECEIVED_AT, null, "corr-1",
                List.of(), null, null, Map.of(), "attached", "none", null, history);
    }

    private ResultActions submit(String json) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void submit_valid_returnsAcceptedAndPassesHeadersToService() throws Exception {
        when(service.submit(any(), eq("idem-1"), eq("corr-123")))
                .thenReturn(ack(LinkStatus.LINKED, "corr-123", "idem-1"));

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "corr-123")
                        .header("Idempotency-Key", "idem-1")
                        .content(validBody().toString()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.resultId").value(RESULT_ID))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.taskDefinitionId").value("fiber_acceptance_test"))
                .andExpect(jsonPath("$.evidenceSlot").value("otdr"))
                .andExpect(jsonPath("$.correlationId").value("corr-123"))
                .andExpect(jsonPath("$.idempotencyKey").value("idem-1"))
                .andExpect(jsonPath("$.externalOrderId").doesNotExist());
    }

    @Test
    void submit_duplicate_returnsAcceptedWithDuplicateLinkStatus() throws Exception {
        when(service.submit(any(), isNull(), isNull()))
                .thenReturn(ack(LinkStatus.DUPLICATE, null, "EXFO-TestCloud:OTDR-1"));

        submit(validBody().toString())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.resultId").value(RESULT_ID));
    }

    @Test
    void submit_idempotencyKeyConflict_returnsConflict() throws Exception {
        when(service.submit(any(), any(), any()))
                .thenThrow(new BusinessRuleViolationException("Idempotency-Key 'k' was already used for a different test result"));

        submit(validBody().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail", containsString("'k'")));
    }

    @Test
    void submit_unknownWorkOrder_returnsUnprocessableEntity() throws Exception {
        when(service.submit(any(), any(), any()))
                .thenThrow(new TestResultReferenceException("unknown-work-order", "Work order 'wo-1' not found"));

        submit(validBody().toString())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("about:blank#unknown-work-order"))
                .andExpect(jsonPath("$.detail").value("Work order 'wo-1' not found"));
    }

    @Test
    void submit_serviceValidationError_returnsBadRequestWithErrors() throws Exception {
        when(service.submit(any(), any(), any()))
                .thenThrow(new TestResultValidationException(List.of("testType: must be one of: OTDR")));

        submit(validBody().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("about:blank#validation"))
                .andExpect(jsonPath("$.errors", hasItem("testType: must be one of: OTDR")));
    }

    @Test
    void submit_missingMandatoryFields_returnsBadRequestListingEachField() throws Exception {
        submit("{\"results\": []}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors", hasSize(6)))
                .andExpect(jsonPath("$.errors", hasItem("externalResultId: must not be blank")))
                .andExpect(jsonPath("$.errors", hasItem("sourceSystem: must not be blank")))
                .andExpect(jsonPath("$.errors", hasItem("testType: must not be blank")))
                .andExpect(jsonPath("$.errors", hasItem("status: must not be blank")))
                .andExpect(jsonPath("$.errors", hasItem("measuredAt: must not be null")))
                .andExpect(jsonPath(
                        "$.errors", hasItem("orderReferenceProvided: workOrderId or externalOrderId is required")));
        verifyNoInteractions(service);
    }

    @Test
    void submit_invalidStatus_returnsBadRequest() throws Exception {
        ObjectNode body = validBody();
        body.put("status", "PASS");

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("status: must be one of: passed, failed, error")));
    }

    @Test
    void submit_invalidMeasurementStatus_returnsBadRequest() throws Exception {
        ObjectNode body = validBody();
        ((ObjectNode) body.get("results").get(0)).put("status", "ok");

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("results[0].status: must be one of: passed, failed, error")));
    }

    @Test
    void submit_documentWithoutContent_returnsBadRequest() throws Exception {
        ObjectNode body = validBody();
        body.putObject("document").put("fileName", "trace.sor");

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("document.contentProvided: url or contentBase64 is required")));
    }

    @Test
    void submit_malformedJson_returnsBadRequest() throws Exception {
        submit("{\"externalResultId\": ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("about:blank#malformed-request"))
                .andExpect(jsonPath("$.detail").value("Request body is missing or is not valid JSON"));
    }

    @Test
    void submit_invalidMeasuredAtFormat_returnsBadRequestNamingField() throws Exception {
        ObjectNode body = validBody();
        body.put("measuredAt", "yesterday");

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("'measuredAt'")));
    }

    @Test
    void get_existing_returnsResultWithHistory() throws Exception {
        TestResultEvent received = new TestResultEvent(
                "received", LinkStatus.LINKED, null, "corr-1", "accepted", null, RECEIVED_AT);
        when(service.get(RESULT_ID)).thenReturn(response(List.of(received)));

        mockMvc.perform(get(URL + "/" + RESULT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultId").value(RESULT_ID))
                .andExpect(jsonPath("$.status").value("passed"))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.measuredAt").value("2026-12-17T14:32:10.512Z"))
                .andExpect(jsonPath("$.history[0].eventType").value("received"))
                .andExpect(jsonPath("$.history[0].details").doesNotExist());
    }

    @Test
    void get_unknown_returnsNotFound() throws Exception {
        when(service.get("missing")).thenThrow(new ResourceNotFoundException("Test result not found: missing"));

        mockMvc.perform(get(URL + "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("about:blank#not-found"))
                .andExpect(jsonPath("$.detail").value("Test result not found: missing"));
    }

    @Test
    void list_byWorkOrder_returnsArray() throws Exception {
        when(service.listByWorkOrder("wo-1")).thenReturn(List.of(response(null)));

        mockMvc.perform(get(URL).param("workOrderId", "wo-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].workOrderId").value("wo-1"))
                .andExpect(jsonPath("$[0].history").doesNotExist());
    }

    @Test
    void list_unknownWorkOrder_returnsNotFound() throws Exception {
        when(service.listByWorkOrder("nope")).thenThrow(new ResourceNotFoundException("Work order not found: nope"));

        mockMvc.perform(get(URL).param("workOrderId", "nope")).andExpect(status().isNotFound());
    }

    @Test
    void list_withoutWorkOrderId_returnsBadRequest() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("workOrderId: is required")));
        verifyNoInteractions(service);
    }
}
