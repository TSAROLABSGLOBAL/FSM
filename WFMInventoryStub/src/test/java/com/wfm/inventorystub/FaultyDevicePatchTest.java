package com.wfm.inventorystub;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.inventorystub.domain.ResourceEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * PATCH on the four resource paths can update lifecycle state and fault attributes. A real
 * {@code faultStatus} change derives {@code resourceStatus} and writes a history event sourced
 * {@code PATCH}. Other patched fields keep their previous behaviour.
 */
class FaultyDevicePatchTest extends AbstractInventoryStubTest {

    private static final String INSTALLED_ID = "TEST-PATCH-ONT-1";
    private static final String SPARE_ID = "TEST-PATCH-ONT-2";
    private static final String EQUIPMENT_ID = "TEST-PATCH-EQ-1";
    private static final String LOGICAL_ID = "TEST-PATCH-LD-1";

    @BeforeEach
    void seedFixtures() {
        givenInstalledOnt(INSTALLED_ID, "SNPATCH0001", "00:AA:BB:CC:DD:01", "CUST-PATCH-1",
                "PLACE-CUST-CHI-101");
        givenSpareOnt(SPARE_ID, "SNPATCH0002", "VAN-123");
        save(stock("Equipment", EQUIPMENT_ID, "Fiber drop cable", "CABLE-DROP"));
        save(stock("LogicalDevice", LOGICAL_ID, "VLAN profile", "VLAN-100"));
    }

    @Test
    @DisplayName("PATCH /resource updates fault characteristics and keeps an installed device Installed")
    void patchResourceMarksInstalledDeviceFaulty() throws Exception {
        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lifecycleState": "FAULTY",
                                  "faultStatus": "FAULTY",
                                  "faultCode": "ONT-LOS",
                                  "faultSeverity": "CRITICAL",
                                  "faultReason": "No light",
                                  "faultDescription": "ONT lost optical signal",
                                  "faultReportedBy": "tech-001",
                                  "faultTaskId": "TASK-9",
                                  "faultWorkOrderId": "WO-9",
                                  "faultReportId": "FR-9",
                                  "faultEvidenceRefs": ["photo-1", "photo-2"],
                                  "actor": "tech-001"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("FAULTY"))
                .andExpect(jsonPath("$.resourceStatus").value("Installed"))
                .andExpect(jsonPath("$.customerId").value("CUST-PATCH-1"))
                .andExpect(jsonPath("$.fault.status").value("FAULTY"))
                .andExpect(jsonPath("$.fault.faultCode").value("ONT-LOS"))
                .andExpect(jsonPath("$.fault.severity").value("CRITICAL"))
                .andExpect(jsonPath("$.fault.faultReason").value("No light"))
                .andExpect(jsonPath("$.fault.faultCount").value(1))
                .andExpect(jsonPath("$.fault.faultEvidenceRefs[0]").value("photo-1"));

        mvc.perform(get(base + "/resource/" + INSTALLED_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(2))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].source",
                        contains("PATCH")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].recordedBy",
                        contains("tech-001")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].faultCode",
                        contains("ONT-LOS")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'LIFECYCLE_CHANGED')].source",
                        contains("F4/PATCH")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'LIFECYCLE_CHANGED')].fromLifecycleState",
                        contains("INSTALLED")));
    }

    @Test
    @DisplayName("PATCH /physicalDevice derives Alarm for faulty warehouse stock")
    void patchPhysicalDeviceDerivesAlarm() throws Exception {
        mvc.perform(patch(base + "/physicalDevice/" + SPARE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"faultStatus":"faulty","faultCode":"PWR-FAIL","actor":"warehouse-ops"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Alarm"))
                .andExpect(jsonPath("$.lifecycleState").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.fault.status").value("FAULTY"))
                .andExpect(jsonPath("$.fault.faultCode").value("PWR-FAIL"))
                .andExpect(jsonPath("$.fault.severity").value("MAJOR"));

        mvc.perform(get(base + "/resource/" + SPARE_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(1))
                .andExpect(jsonPath("$.events[0].eventType").value("FAULT_REPORTED"))
                .andExpect(jsonPath("$.events[0].source").value("PATCH"))
                .andExpect(jsonPath("$.events[0].recordedBy").value("warehouse-ops"));
    }

    @Test
    @DisplayName("PATCH /equipment accepts fault fields as resource characteristics and can clear them")
    void patchEquipmentClearsFaultFromCharacteristics() throws Exception {
        mvc.perform(patch(base + "/equipment/" + EQUIPMENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "resourceCharacteristic": [
                                    {"name": "faultStatus", "value": "FAULTY"},
                                    {"name": "faultCode", "value": "CABLE-CUT"},
                                    {"name": "faultSeverity", "value": "MINOR"},
                                    {"name": "stockLocation", "value": "VAN-9"}
                                  ]
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Alarm"))
                .andExpect(jsonPath("$.fault.status").value("FAULTY"))
                .andExpect(jsonPath("$.fault.faultCode").value("CABLE-CUT"))
                .andExpect(jsonPath("$.fault.severity").value("MINOR"))
                .andExpect(jsonPath("$.resourceCharacteristic[?(@.name == 'stockLocation')].value",
                        contains("VAN-9")))
                .andExpect(jsonPath("$.resourceCharacteristic[?(@.name == 'faultStatus')]").isEmpty());

        mvc.perform(patch(base + "/equipment/" + EQUIPMENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"faultStatus":"NONE","faultClearedBy":"warehouse-ops","actor":"warehouse-ops"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Available"))
                .andExpect(jsonPath("$.fault.status").value("NONE"))
                .andExpect(jsonPath("$.fault.faultCode").value("CABLE-CUT"));

        mvc.perform(get(base + "/resource/" + EQUIPMENT_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(2))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_CLEARED')].source",
                        contains("PATCH")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].source",
                        contains("PATCH")));
    }

    @Test
    @DisplayName("PATCH /logicalDevice derives Alarm, and a repeated FAULTY does not write another event")
    void patchLogicalDeviceAndRepeatIsIdempotent() throws Exception {
        String body = """
                {"faultStatus":"FAULTY","faultCode":"PROFILE-MISMATCH","faultReason":"VLAN missing"}
                """;
        mvc.perform(patch(base + "/logicalDevice/" + LOGICAL_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Alarm"))
                .andExpect(jsonPath("$.fault.faultCount").value(1));

        mvc.perform(patch(base + "/logicalDevice/" + LOGICAL_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"faultStatus":"FAULTY","faultReason":"VLAN still missing"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Alarm"))
                .andExpect(jsonPath("$.fault.faultCount").value(1))
                .andExpect(jsonPath("$.fault.faultReason").value("VLAN still missing"));

        mvc.perform(get(base + "/resource/" + LOGICAL_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(1))
                .andExpect(jsonPath("$.events[0].source").value("PATCH"));
    }

    @Test
    @DisplayName("PATCH still applies non-fault fields and does not invent a fault event")
    void patchLeavesOtherFieldsAlone() throws Exception {
        mvc.perform(patch(base + "/physicalDevice/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lifecycleSubState":"ASSIGNED","customerId":"CUST-PATCH-2","assetTag":"AST-RELABEL"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleSubState").value("ASSIGNED"))
                .andExpect(jsonPath("$.customerId").value("CUST-PATCH-2"))
                .andExpect(jsonPath("$.assetTag").value("AST-RELABEL"))
                .andExpect(jsonPath("$.resourceStatus").value("Installed"))
                .andExpect(jsonPath("$.lifecycleState").value("INSTALLED"))
                .andExpect(jsonPath("$.fault").doesNotExist());

        mvc.perform(get(base + "/resource/" + INSTALLED_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(0));
    }

    @Test
    @DisplayName("an explicit resourceStatus is applied before fault derivation")
    void explicitResourceStatusIsAppliedThenDerived() throws Exception {
        mvc.perform(patch(base + "/resource/" + SPARE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resourceStatus":"Reserved","faultStatus":"FAULTY","faultCode":"PWR-FAIL"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Reserved"))
                .andExpect(jsonPath("$.fault.status").value("FAULTY"));
    }

    @Test
    @DisplayName("PATCH: 404 for an unknown resource on each device path")
    void patchUnknownResource() throws Exception {
        mvc.perform(patch(base + "/resource/NO-SUCH-DEVICE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"FAULTY\",\"faultCode\":\"X\"}"))
                .andExpect(status().isNotFound())
                .andExpect(status().reason("Resource not found: NO-SUCH-DEVICE"));

        mvc.perform(patch(base + "/physicalDevice/NO-SUCH-DEVICE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycleState\":\"INSTALLED\"}"))
                .andExpect(status().isNotFound());

        mvc.perform(patch(base + "/equipment/NO-SUCH-DEVICE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"NONE\"}"))
                .andExpect(status().isNotFound());

        mvc.perform(patch(base + "/logicalDevice/NO-SUCH-DEVICE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lifecycleState\":\"PLANNED\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PATCH: 400 for an unknown faultStatus, unknown severity, or FAULTY without a code")
    void patchRejectsInvalidFaultFields() throws Exception {
        mvc.perform(patch(base + "/resource/" + INSTALLED_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"BROKEN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("Unknown faultStatus 'BROKEN' (expected one of NONE | FAULTY)"));

        mvc.perform(patch(base + "/physicalDevice/" + SPARE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"FAULTY\",\"faultCode\":\"PWR\",\"faultSeverity\":\"HUGE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason(containsString("Unknown faultSeverity 'HUGE'")));

        mvc.perform(patch(base + "/logicalDevice/" + LOGICAL_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"FAULTY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("faultCode is required when setting faultStatus to FAULTY"));

        mvc.perform(patch(base + "/equipment/" + EQUIPMENT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rmaNumber\":\"RMA-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("rmaNumber is managed by POST /resource/{id}/disposition"));
    }

    @Test
    @DisplayName("PATCH: 409 when a terminal lifecycle state is marked faulty")
    void patchRejectsFaultOnTerminalLifecycle() throws Exception {
        mvc.perform(post(base + "/resource/" + SPARE_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SCRAP\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("SCRAPPED"));

        mvc.perform(patch(base + "/resource/" + SPARE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultStatus\":\"FAULTY\",\"faultCode\":\"CRUSHED\"}"))
                .andExpect(status().isConflict())
                .andExpect(status().reason("Resource " + SPARE_ID
                        + " is in terminal lifecycleState SCRAPPED and cannot be marked faulty"));

        mvc.perform(get(base + "/resource/" + SPARE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("SCRAPPED"))
                .andExpect(jsonPath("$.fault").doesNotExist());
    }

    private ResourceEntity stock(String type, String id, String name, String partNumber) {
        ResourceEntity entity = new ResourceEntity();
        entity.setId(id);
        entity.setType(type);
        entity.setName(name);
        entity.setPartNumber(partNumber);
        entity.setResourceStatus("Available");
        entity.setLifecycleState("UNAVAILABLE");
        entity.setLifecycleSubState("UNASSIGNED");
        entity.setStockLocation("WAREHOUSE-CENTRAL");
        return entity;
    }
}
