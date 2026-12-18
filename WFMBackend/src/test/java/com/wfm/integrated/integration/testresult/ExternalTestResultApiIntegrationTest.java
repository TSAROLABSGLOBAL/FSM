package com.wfm.integrated.integration.testresult;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Full context with security filters: API key enforcement and correlation id propagation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "wfm.integration.ingest.api-key=" + TestResultIntegrationTest.API_KEY)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class TestResultIntegrationTest extends PostgresIntegrationTest {

    static final String API_KEY = "test-results-key";
    private static final String URL = "/integration/test-results";

    @Autowired
    private MockMvc mockMvc;

    private static String body(String externalResultId, String status) {
        return """
                {
                  "externalResultId": "%s",
                  "sourceSystem": "Viavi-StrataSync",
                  "externalOrderId": "OSM-42",
                  "taskId": "task-42",
                  "testType": "POWER_METER",
                  "status": "%s",
                  "measuredAt": "%s",
                  "results": [{"name": "rxPower", "value": -18.4, "unit": "dBm"}],
                  "device": {"model": "OLP-87", "serialNumber": "V-1"},
                  "attributes": {"port": "PON-3"}
                }
                """.formatted(externalResultId, status, Instant.now().minusSeconds(300));
    }

    private static MockHttpServletRequestBuilder authorized(String json) {
        return post(URL).contentType(MediaType.APPLICATION_JSON).header("X-API-Key", API_KEY).content(json);
    }

    @Test
    void submit_withoutApiKey_isUnauthorized() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body("IT-NOKEY", "passed")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void submit_withApiKey_isAcceptedAndEchoesCorrelationId() throws Exception {
        mockMvc.perform(authorized(body("IT-" + UUID.randomUUID(), "failed")).header("X-Correlation-Id", "it-corr-1"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Correlation-Id", "it-corr-1"))
                .andExpect(jsonPath("$.linkStatus").value("linked"))
                .andExpect(jsonPath("$.correlationId").value("it-corr-1"));
    }

    @Test
    void submit_duplicateWithIdempotencyKey_returnsDuplicate() throws Exception {
        String json = body("IT-" + UUID.randomUUID(), "error");
        String key = "it-" + UUID.randomUUID();

        mockMvc.perform(authorized(json).header("Idempotency-Key", key))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("linked"));
        mockMvc.perform(authorized(json).header("Idempotency-Key", key))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.linkStatus").value("duplicate"))
                .andExpect(jsonPath("$.idempotencyKey").value(key));
    }

    @Test
    void submit_invalidStatus_returnsProblemDetail() throws Exception {
        mockMvc.perform(authorized(body("IT-" + UUID.randomUUID(), "unknown")).header("X-Correlation-Id", "it-corr-2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasItem("status: must be one of: passed, failed, error")))
                .andExpect(jsonPath("$.correlationId").value("it-corr-2"));
    }
}
