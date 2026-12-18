package com.wfm.integrated.integration.testresult.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.integration.testresult.TestResultIdempotencyRegistry;
import com.wfm.integrated.integration.testresult.TestResultIntakeService;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(controllers = TestResultController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({
    GlobalExceptionHandler.class,
    WebMvcTestSupport.class,
    TestResultExceptionHandler.class,
    TestResultIntakeService.class,
    TestResultIdempotencyRegistry.class
})
class TestResultControllerTest {

    private static final String URL = "/integration/test-results";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private ObjectNode validBody() {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("externalResultId", "OTDR-" + UUID.randomUUID());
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

    private ResultActions submit(String json) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void submit_validRequestWithTask_returnsAcceptedLinked() throws Exception {
        ObjectNode body = validBody();

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "corr-123")
                        .header("Idempotency-Key", "idem-" + UUID.randomUUID())
                        .content(body.toString()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.resultId").isNotEmpty())
                .andExpect(jsonPath("$.externalResultId").value(body.get("externalResultId").asText()))
                .andExpect(jsonPath("$.taskId").value("task-1"))
                .andExpect(jsonPath("$.correlationId").value("corr-123"))
                .andExpect(jsonPath("$.idempotencyKey", containsString("idem-")));
    }

    @Test
    void submit_externalOrderIdWithoutTask_returnsPendingTask() throws Exception {
        ObjectNode body = validBody();
        body.remove("workOrderId");
        body.remove("taskId");
        body.put("externalOrderId", "OSM-1");

        submit(body.toString())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("pending_task"))
                .andExpect(jsonPath("$.externalOrderId").value("OSM-1"))
                .andExpect(jsonPath("$.taskId").doesNotExist());
    }

    @Test
    void submit_oldMeasurement_returnsLate() throws Exception {
        ObjectNode body = validBody();
        body.put("measuredAt", Instant.now().minus(10, ChronoUnit.DAYS).toString());

        submit(body.toString()).andExpect(status().isAccepted()).andExpect(jsonPath("$.linkStatus").value("late"));
    }

    @Test
    void submit_duplicate_returnsAcceptedDuplicateWithSameResultId() throws Exception {
        String json = validBody().toString();
        String first = submit(json).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String resultId = objectMapper.readTree(first).get("resultId").asText();

        submit(json)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.resultId").value(resultId));
    }

    @Test
    void submit_idempotencyKeyReusedForDifferentResult_returnsConflict() throws Exception {
        String key = "idem-" + UUID.randomUUID();
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key)
                        .content(validBody().toString()))
                .andExpect(status().isAccepted());

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).header("Idempotency-Key", key)
                        .content(validBody().toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail", containsString(key)));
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
    void submit_futureMeasuredAt_returnsBadRequest() throws Exception {
        ObjectNode body = validBody();
        body.put("measuredAt", Instant.now().plus(1, ChronoUnit.DAYS).toString());

        submit(body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("measuredAt must not be in the future"));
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
}
