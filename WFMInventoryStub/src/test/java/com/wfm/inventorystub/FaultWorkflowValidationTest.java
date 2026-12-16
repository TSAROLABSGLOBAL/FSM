package com.wfm.inventorystub;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.inventorystub.domain.LifecycleState;
import com.wfm.inventorystub.domain.ResourceEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Validation and error handling across the faulty-device replacement endpoints.
 *
 * <p>Failures raised as {@code ResponseStatusException} are asserted through the status reason,
 * which is what Spring Boot's error handling renders as the {@code message} of the error body.
 */
class FaultWorkflowValidationTest extends AbstractInventoryStubTest {

    private static final String INSTALLED_ID = "TEST-VAL-ONT-1";
    private static final String SPARE_ID = "TEST-VAL-ONT-2";
    private static final String OTHER_INSTALLED_ID = "TEST-VAL-ONT-3";
    private static final String ROUTER_SPARE_ID = "TEST-VAL-RTR-1";

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seedFixtures() {
        givenInstalledOnt(INSTALLED_ID, "SNVAL0001", "00:AA:BB:CC:EE:01", "CUST-VAL-1",
                "PLACE-CUST-CHI-101");
        givenSpareOnt(SPARE_ID, "SNVAL0002", "VAN-123");
        givenInstalledOnt(OTHER_INSTALLED_ID, "SNVAL0003", "00:AA:BB:CC:EE:03", "CUST-VAL-3",
                "PLACE-CUST-CHI-102");
        ResourceEntity router = new ResourceEntity();
        router.setId(ROUTER_SPARE_ID);
        router.setType("PhysicalDevice");
        router.setName("Wi-Fi Router");
        router.setPartNumber("RTR-9000");
        router.setSerialNumber("SNVAL0004");
        router.setManufacturer("TP-Link");
        router.setModelNumber("DJE-AX1800");
        router.setCategory("Router");
        router.setResourceStatus("Available");
        router.setLifecycleState("UNAVAILABLE");
        router.setLifecycleSubState("UNASSIGNED");
        router.setStockLocation("VAN-123");
        save(router);
    }

    // ---- reportFault ----

    @Test
    @DisplayName("reportFault: 404 for an unknown resource")
    void reportFaultUnknownResource() throws Exception {
        mvc.perform(post(base + "/resource/NO-SUCH-DEVICE/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-LOS\"}"))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("Resource not found: NO-SUCH-DEVICE"));
    }

    @Test
    @DisplayName("reportFault: 400 naming the field when faultCode is missing")
    void reportFaultMissingFaultCode() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"severity\":\"MAJOR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("faultCode"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("faultCode is required"))
                .andExpect(jsonPath("$.message").value("faultCode: faultCode is required"));
    }

    @Test
    @DisplayName("reportFault: 400 for an unknown severity")
    void reportFaultUnknownSeverity() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-LOS\",\"severity\":\"CATASTROPHIC\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason(
                        "Unknown severity 'CATASTROPHIC' (expected one of CRITICAL | MAJOR | MINOR | WARNING)"));
    }

    @Test
    @DisplayName("reportFault: 409 when a fault is already open")
    void reportFaultTwice() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-LOS\"}"))
                .andExpect(status().isOk());

        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-NO-SYNC\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("reportFault: field aliases from the mobile/NMS payloads are accepted")
    void reportFaultAcceptsAliases() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "ONT-LOS",
                                  "faultSeverity": "MINOR",
                                  "symptom": "Intermittent drops",
                                  "raisedBy": "nms-collector",
                                  "troubleTicketId": "TT-7777"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fault.faultCode").value("ONT-LOS"))
                .andExpect(jsonPath("$.fault.severity").value("MINOR"))
                .andExpect(jsonPath("$.fault.description").value("Intermittent drops"))
                .andExpect(jsonPath("$.fault.reportedBy").value("nms-collector"))
                .andExpect(jsonPath("$.fault.ticketId").value("TT-7777"));
    }

    // ---- clearFault ----

    @Test
    @DisplayName("clearFault: 409 when no fault is open")
    void clearFaultWithoutOpenFault() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/clearFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Resource " + INSTALLED_ID + " has no open fault to clear"));
    }

    @Test
    @DisplayName("clearFault: 404 for an unknown resource")
    void clearFaultUnknownResource() throws Exception {
        mvc.perform(post(base + "/resource/NO-SUCH-DEVICE/clearFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    // ---- faultHistory ----

    @Test
    @DisplayName("faultHistory: 404 for an unknown resource, empty timeline for a healthy one")
    void faultHistoryEdgeCases() throws Exception {
        mvc.perform(get(base + "/resource/NO-SUCH-DEVICE/faultHistory"))
                .andExpect(status().isNotFound());

        mvc.perform(get(base + "/resource/" + INSTALLED_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(0))
                .andExpect(jsonPath("$.events").isEmpty())
                .andExpect(jsonPath("$.currentFault").doesNotExist());
    }

    // ---- replace ----

    @Test
    @DisplayName("replace: 400 when replacementResourceId is missing")
    void replaceWithoutReplacementId() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"faulty\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("replacementResourceId"));
    }

    @Test
    @DisplayName("replace: 400 when the replacement is the device itself")
    void replaceWithItself() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + INSTALLED_ID + "\",\"reason\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason(
                        "replacementResourceId must differ from the resource being replaced"));
    }

    @Test
    @DisplayName("replace: 404 when the replacement does not exist")
    void replaceWithUnknownReplacement() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"NO-SUCH-SPARE\",\"reason\":\"x\"}"))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("Replacement resource not found: NO-SUCH-SPARE"));
    }

    @Test
    @DisplayName("replace: 400 when the device has no open fault and no reason was given")
    void replaceHealthyDeviceWithoutReason() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + SPARE_ID + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("replace: 409 when the spare is already in service")
    void replaceWithInstalledSpare() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + OTHER_INSTALLED_ID + "\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Replacement " + OTHER_INSTALLED_ID
                        + " is not available (resourceStatus: Installed); expected Available or Reserved"));
    }

    @Test
    @DisplayName("replace: 409 when the spare is a different kind of device")
    void replaceWithMismatchedCategory() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + ROUTER_SPARE_ID + "\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Replacement category Router does not match ONT"));
    }

    @Test
    @DisplayName("replace: 409 when the device was already replaced")
    void replaceTwice() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + SPARE_ID + "\",\"reason\":\"faulty\"}"))
                .andExpect(status().isOk());

        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + ROUTER_SPARE_ID + "\",\"reason\":\"faulty\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason(
                        "Resource " + INSTALLED_ID + " was already replaced by " + SPARE_ID));
    }

    @Test
    @DisplayName("replace: 409 when the spare itself is faulty")
    void replaceWithFaultySpare() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"DOA\"}"))
                .andExpect(status().isOk())
                // faulty stock leaves the availability pool
                .andExpect(jsonPath("$.resourceStatus").value("Alarm"));

        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + SPARE_ID + "\",\"reason\":\"x\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Replacement " + SPARE_ID + " is itself faulty (DOA)"));
    }

    // ---- disposition ----

    @Test
    @DisplayName("disposition: 400 for an unknown action")
    void dispositionUnknownAction() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"INCINERATE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("Unknown disposition action 'INCINERATE' (expected one of "
                        + "REPAIR | RESTOCK | RETURN_TO_VENDOR | RMA | SCRAP)"));
    }

    @Test
    @DisplayName("disposition: 400 when an RMA has no rmaNumber")
    void dispositionRmaWithoutNumber() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RMA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("rmaNumber is required for disposition action RMA"));
    }

    @Test
    @DisplayName("disposition: 400 when action is missing")
    void dispositionWithoutAction() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rmaNumber\":\"RMA-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("action"));
    }

    @Test
    @DisplayName("disposition: 409 while the device is still in service")
    void dispositionOnInServiceDevice() throws Exception {
        mvc.perform(post(base + "/resource/" + INSTALLED_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SCRAP\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Resource " + INSTALLED_ID
                        + " is still in service; replace it before recording a disposition"));
    }

    @Test
    @DisplayName("disposition: 404 for an unknown resource")
    void dispositionUnknownResource() throws Exception {
        mvc.perform(post(base + "/resource/NO-SUCH-DEVICE/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SCRAP\"}"))
                .andExpect(status().isNotFound());
    }

    // ---- lifecycle guards on PATCH ----

    @Test
    @DisplayName("PATCH: 409 on a move out of a terminal lifecycle state")
    void patchOutOfTerminalStateRejected() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SCRAP\",\"notes\":\"Crushed in the van\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("SCRAPPED"));

        mvc.perform(patch(base + "/resource/" + SPARE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycleState\":\"INSTALLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Resource " + SPARE_ID
                        + " is in terminal lifecycleState SCRAPPED and cannot move to INSTALLED"));

        // a second disposition under a different action is refused too
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RESTOCK\"}"))
                .andExpect(status().isConflict());

        // but a status update on the recorded action still goes through
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SCRAP\",\"status\":\"COMPLETED\","
                                + "\"notes\":\"Scrap certificate SC-2026-0100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disposition.notes").value("Scrap certificate SC-2026-0100"));
    }

    @Test
    @DisplayName("PATCH: 400 when disposition or replacement fields are patched directly")
    void patchRejectsWorkflowManagedFields() throws Exception {
        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rmaNumber\":\"RMA-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("rmaNumber is managed by POST /resource/{id}/disposition"));

        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacedByResourceId\":\"" + SPARE_ID + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason(
                        "replacedByResourceId is managed by POST /resource/{id}/replace"));
    }

    @Test
    @DisplayName("PATCH: lifecycle and asset updates are applied and audited")
    void patchAppliesLifecycleAndAssetFields() throws Exception {
        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lifecycleState": "PENDING_RETURN",
                                  "assetTag": "AST-RELABELLED-1",
                                  "actor": "warehouse-ops"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("PENDING_RETURN"))
                .andExpect(jsonPath("$.assetTag").value("AST-RELABELLED-1"));

        mvc.perform(get(base + "/resource/" + INSTALLED_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(1))
                .andExpect(jsonPath("$.events[0].eventType").value("LIFECYCLE_CHANGED"))
                .andExpect(jsonPath("$.events[0].fromLifecycleState").value("INSTALLED"))
                .andExpect(jsonPath("$.events[0].toLifecycleState").value("PENDING_RETURN"))
                .andExpect(jsonPath("$.events[0].recordedBy").value("warehouse-ops"))
                .andExpect(jsonPath("$.events[0].source").value("F4/PATCH"));
    }

    @Test
    @DisplayName("PATCH accepts PENDING_REMOVE, the in-place faulty lifecycle state")
    void patchAcceptsPendingRemove() throws Exception {
        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycleState\":\"PENDING_REMOVE\",\"actor\":\"tech-001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("PENDING_REMOVE"));

        mvc.perform(get(base + "/resource/" + INSTALLED_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].source").value("F4/PATCH"))
                .andExpect(jsonPath("$.events[0].toLifecycleState").value("PENDING_REMOVE"));
    }

    @Test
    @DisplayName("migration adds the faulty-device replacement columns")
    void faultReplacementColumnsExist() {
        assertThat(LifecycleState.isKnown("PENDING_REMOVE")).isTrue();
        assertThat(columnCount("UIM_RESOURCE",
                "FAULT_STATUS", "FAULT_CODE", "FAULT_SEVERITY", "FAULT_REASON",
                "FAULT_REPORTED_AT", "FAULT_REPORTED_BY", "FAULT_TASK_ID", "FAULT_WORK_ORDER_ID",
                "FAULT_REPORT_ID", "FAULT_EVIDENCE_REFS", "DISPOSITION", "RMA_NUMBER",
                "REPLACED_BY_RESOURCE_ID", "REPLACES_RESOURCE_ID", "REPLACED_AT")).isEqualTo(15);
        assertThat(columnCount("UIM_RESOURCE_FAULT_EVENT", "SOURCE", "FAULT_REASON",
                "FAULT_REPORT_ID", "EVIDENCE_REFS")).isEqualTo(4);
    }

    private int columnCount(String table, String... columns) {
        String placeholders = String.join(",", java.util.Collections.nCopies(columns.length, "?"));
        Object[] args = new Object[columns.length + 1];
        args[0] = table;
        System.arraycopy(columns, 0, args, 1, columns.length);
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                WHERE UPPER(TABLE_NAME) = ? AND UPPER(COLUMN_NAME) IN (%s)
                """.formatted(placeholders), Integer.class, args);
        return count == null ? 0 : count;
    }
}
