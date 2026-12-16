package com.wfm.inventorystub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.inventorystub.config.DataSeeder;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Walks the whole faulty-device replacement workflow end to end:
 * search installed → report fault → find replacement → replace → update lifecycle → disposition.
 */
class FaultyDeviceReplacementFlowTest extends AbstractInventoryStubTest {

    private static final String FAULTY_ID = "TEST-FLOW-ONT-1";
    private static final String SPARE_ID = "TEST-FLOW-ONT-2";
    private static final String SERIAL = "SNFLOW0001";
    private static final String MAC = "00:AA:BB:CC:DD:01";
    private static final String CUSTOMER = "CUST-FLOW-1";
    private static final String PREMISE = "PLACE-CUST-CHI-101";

    @BeforeEach
    void seedFixtures() {
        givenInstalledOnt(FAULTY_ID, SERIAL, MAC, CUSTOMER, PREMISE);
        givenSpareOnt(SPARE_ID, "SNFLOW0002", "VAN-123");
    }

    @Test
    @DisplayName("search → report fault → replace → lifecycle → disposition → history")
    void fullReplacementFlow() throws Exception {
        // 1. Find the customer's in-service device from the serial the technician read off the label.
        mvc.perform(get(base + "/resource/installed").param("serialNumber", SERIAL))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(FAULTY_ID))
                .andExpect(jsonPath("$[0].resourceStatus").value("Installed"))
                .andExpect(jsonPath("$[0].customerId").value(CUSTOMER))
                .andExpect(jsonPath("$[0].fault").doesNotExist());

        // 2. Report the fault that brought the technician out.
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "faultCode": "ONT-LOS",
                                  "severity": "critical",
                                  "description": "No downstream light on the PON port",
                                  "faultReason": "No downstream light on the PON port",
                                  "reportedBy": "tech-001",
                                  "ticketId": "TT-9001",
                                  "workOrderId": "WFM-FIBR-2026-0099",
                                  "taskId": "equipment-replacement-step-1",
                                  "faultReportId": "fr-flow-9001",
                                  "faultEvidenceRefs": ["photo_881", "photo_882"]
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fault.status").value("FAULTY"))
                .andExpect(jsonPath("$.fault.faultCode").value("ONT-LOS"))
                .andExpect(jsonPath("$.fault.severity").value("CRITICAL"))
                .andExpect(jsonPath("$.fault.faultReason").value("No downstream light on the PON port"))
                .andExpect(jsonPath("$.fault.ticketId").value("TT-9001"))
                .andExpect(jsonPath("$.fault.faultTaskId").value("equipment-replacement-step-1"))
                .andExpect(jsonPath("$.fault.faultWorkOrderId").value("WFM-FIBR-2026-0099"))
                .andExpect(jsonPath("$.fault.faultReportId").value("fr-flow-9001"))
                .andExpect(jsonPath("$.fault.faultEvidenceRefs", contains("photo_881", "photo_882")))
                .andExpect(jsonPath("$.fault.faultCount").value(1))
                .andExpect(jsonPath("$.lifecycleState").value("FAULTY"))
                // still physically at the premise, so it stays findable as an installed device
                .andExpect(jsonPath("$.resourceStatus").value("Installed"));

        ResourceEntity reported = reload(FAULTY_ID);
        assertThat(reported.getFaultStatus()).isEqualTo("FAULTY");
        assertThat(reported.getFaultCode()).isEqualTo("ONT-LOS");
        assertThat(reported.getFaultSeverity()).isEqualTo("CRITICAL");
        assertThat(reported.getFaultReason()).isEqualTo("No downstream light on the PON port");
        assertThat(reported.getFaultReportedBy()).isEqualTo("tech-001");
        assertThat(reported.getFaultReportedAt()).isNotNull();
        assertThat(reported.getFaultTaskId()).isEqualTo("equipment-replacement-step-1");
        assertThat(reported.getFaultWorkOrderId()).isEqualTo("WFM-FIBR-2026-0099");
        assertThat(reported.getFaultReportId()).isEqualTo("fr-flow-9001");
        assertThat(reported.getFaultEvidenceRefs()).isEqualTo("photo_881;photo_882");
        assertThat(reported.getPreFaultLifecycleState()).isEqualTo("INSTALLED");

        mvc.perform(get(base + "/resource/installed")
                        .param("customerId", CUSTOMER)
                        .param("faultStatus", "FAULTY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(FAULTY_ID));

        // 3. Find a healthy same-model spare on the van.
        mvc.perform(get(base + "/resource")
                        .param("@type", "PhysicalDevice")
                        .param("partNumber", "ONT-3200")
                        .param("resourceStatus", "Available")
                        .param("faultStatus", "NONE")
                        .param("resourceCharacteristic.stockLocation", "VAN-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + SPARE_ID + "')]").exists());

        // 4. Swap: the spare takes over the service, the faulty unit is recovered.
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "replacementResourceId": "%s",
                                  "reason": "ONT loss of signal, hardware fault",
                                  "performedBy": "tech-001",
                                  "workOrderId": "WFM-FIBR-2026-0099",
                                  "taskId": "equipment-replacement-step-2",
                                  "recoveredToLocation": "VAN-123",
                                  "faultyLifecycleState": "FAULTY"
                                }""".formatted(SPARE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replacedResource.id").value(FAULTY_ID))
                .andExpect(jsonPath("$.replacedResource.resourceStatus").value("Suspended"))
                .andExpect(jsonPath("$.replacedResource.lifecycleState").value("FAULTY"))
                .andExpect(jsonPath("$.replacedResource.customerId").doesNotExist())
                .andExpect(jsonPath("$.replacedResource.replacement.replacedByResourceId").value(SPARE_ID))
                .andExpect(jsonPath("$.replacementResource.id").value(SPARE_ID))
                .andExpect(jsonPath("$.replacementResource.resourceStatus").value("Installed"))
                .andExpect(jsonPath("$.replacementResource.lifecycleState").value("INSTALLED"))
                .andExpect(jsonPath("$.replacementResource.lifecycleSubState").value("ASSIGNED"))
                // ownership moved with the service
                .andExpect(jsonPath("$.replacementResource.customerId").value(CUSTOMER))
                .andExpect(jsonPath("$.replacementResource.place").value(PREMISE))
                .andExpect(jsonPath("$.replacementResource.replacement.replacesResourceId").value(FAULTY_ID));

        // The replacement is now the device a serial/MAC search resolves to for this customer.
        mvc.perform(get(base + "/resource/installed").param("customerId", CUSTOMER))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(SPARE_ID));

        // 5. Update the recovered unit's lifecycle on the way back to the warehouse.
        mvc.perform(patch(base + "/resource/" + FAULTY_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lifecycleState": "PENDING_RETURN",
                                  "actor": "tech-001",
                                  "resourceCharacteristic": { "stockLocation": "WAREHOUSE-CENTRAL" }
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("PENDING_RETURN"))
                .andExpect(jsonPath("$.resourceCharacteristic[?(@.name == 'stockLocation')].value")
                        .value(contains("WAREHOUSE-CENTRAL")));

        // 6. Record the RMA disposition.
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "RMA",
                                  "rmaNumber": "RMA-2026-0123",
                                  "vendor": "Nokia",
                                  "carrier": "UPS",
                                  "trackingNumber": "1Z999AA10123456785",
                                  "location": "WAREHOUSE-CENTRAL",
                                  "notes": "Under warranty",
                                  "performedBy": "warehouse-ops"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("RETURNED"))
                .andExpect(jsonPath("$.disposition.action").value("RMA"))
                .andExpect(jsonPath("$.disposition.disposition").value("RMA"))
                .andExpect(jsonPath("$.disposition.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.disposition.rmaNumber").value("RMA-2026-0123"))
                .andExpect(jsonPath("$.disposition.trackingNumber").value("1Z999AA10123456785"))
                .andExpect(jsonPath("$.disposition.recordedBy").value("warehouse-ops"));

        // 7. The whole story is on the faulty device's timeline, newest first.
        mvc.perform(get(base + "/resource/" + FAULTY_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceId").value(FAULTY_ID))
                .andExpect(jsonPath("$.eventCount").value(4))
                .andExpect(jsonPath("$.currentFault.faultCode").value("ONT-LOS"))
                .andExpect(jsonPath("$.replacement.replacedByResourceId").value(SPARE_ID))
                .andExpect(jsonPath("$.disposition.rmaNumber").value("RMA-2026-0123"))
                .andExpect(jsonPath("$.events[*].eventType").value(containsInAnyOrder(
                        "FAULT_REPORTED", "REPLACED", "LIFECYCLE_CHANGED", "DISPOSITION_RECORDED")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].source", contains("F1")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'LIFECYCLE_CHANGED')].source",
                        contains("F4/PATCH")));

        List<ResourceFaultEventEntity> history =
                faultEvents.findByResourceIdOrderByOccurredAtDesc(FAULTY_ID);
        assertThat(history).isSortedAccordingTo((a, b) -> b.getOccurredAt().compareTo(a.getOccurredAt()));
        ResourceEntity afterDisposition = reload(FAULTY_ID);
        assertThat(afterDisposition.getDisposition()).isEqualTo("RMA");
        assertThat(afterDisposition.getRmaNumber()).isEqualTo("RMA-2026-0123");
        assertThat(afterDisposition.getReplacedByResourceId()).isEqualTo(SPARE_ID);
        assertThat(afterDisposition.getReplacedAt()).isNotNull();
        assertThat(reload(SPARE_ID).getReplacesResourceId()).isEqualTo(FAULTY_ID);
        assertThat(reload(SPARE_ID).getReplacedAt()).isNotNull();

        // And the replacement records that it took over.
        mvc.perform(get(base + "/resource/" + SPARE_ID + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(1))
                .andExpect(jsonPath("$.events[0].eventType").value("REPLACEMENT_INSTALLED"))
                .andExpect(jsonPath("$.events[0].relatedResourceId").value(FAULTY_ID))
                .andExpect(jsonPath("$.currentFault").doesNotExist());
    }

    @Test
    @DisplayName("clearFault puts an in-service device back without a swap")
    void faultClearedInPlace() throws Exception {
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-TEMP\",\"severity\":\"MINOR\"}"))
                .andExpect(status().isOk());

        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/clearFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clearedBy\":\"tech-002\",\"resolutionNotes\":\"Reseated the fiber\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fault.status").value("NONE"))
                .andExpect(jsonPath("$.fault.clearedBy").value("tech-002"))
                // the last code is kept for history
                .andExpect(jsonPath("$.fault.faultCode").value("ONT-TEMP"))
                .andExpect(jsonPath("$.lifecycleState").value("INSTALLED"));

        ResourceEntity reloaded = reload(FAULTY_ID);
        assertThat(reloaded.getFaultCount()).isEqualTo(1);
        assertThat(reloaded.getResourceStatus()).isEqualTo("Installed");
        assertThat(reloaded.getPreFaultLifecycleState()).isNull();

        List<ResourceFaultEventEntity> history =
                faultEvents.findByResourceIdOrderByOccurredAtDesc(FAULTY_ID);
        assertThat(history).anyMatch(event -> "F1".equals(event.getSource())
                && "FAULT_REPORTED".equals(event.getEventType()));
        assertThat(history).anyMatch(event -> "F2".equals(event.getSource())
                && "FAULT_CLEARED".equals(event.getEventType()));
    }

    @Test
    @DisplayName("RESTOCK disposition returns a tested-good unit to sellable stock")
    void restockDispositionReturnsUnitToStock() throws Exception {
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/reportFault")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"faultCode\":\"ONT-NO-SYNC\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/replace")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replacementResourceId\":\"" + SPARE_ID + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(post(base + "/resource/" + FAULTY_ID + "/disposition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "restock",
                                  "location": "WAREHOUSE-CENTRAL",
                                  "notes": "Tested good on the bench",
                                  "performedBy": "warehouse-ops"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Available"))
                .andExpect(jsonPath("$.lifecycleState").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.lifecycleSubState").value("UNASSIGNED"))
                .andExpect(jsonPath("$.disposition.action").value("RESTOCK"))
                .andExpect(jsonPath("$.disposition.status").value("COMPLETED"))
                .andExpect(jsonPath("$.fault.status").value("NONE"));

        // Back in the availability search that feeds new assignments.
        mvc.perform(get(base + "/physicalDevice")
                        .param("serialNumber", SERIAL)
                        .param("resourceStatus", "Available"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"));
    }

    @Test
    @DisplayName("seeded demo inventory supports the flow without any fixture setup")
    void seededDemoInventoryIsUsable() throws Exception {
        mvc.perform(get(base + "/resource/installed").param("faultStatus", "FAULTY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + DataSeeder.DEMO_FAULTY_ONT + "')]").exists());

        mvc.perform(get(base + "/resource/" + DataSeeder.DEMO_REPLACED_ONT + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(3))
                .andExpect(jsonPath("$.replacement.replacedByResourceId")
                        .value(DataSeeder.DEMO_REPLACEMENT_ONT))
                .andExpect(jsonPath("$.disposition.action").value("RMA"))
                .andExpect(jsonPath("$.disposition.disposition").value("RMA"))
                .andExpect(jsonPath("$.disposition.rmaNumber").value("RMA-2026-0091"))
                .andExpect(jsonPath("$.currentFault.faultReason")
                        .value("Device does not power on after surge"))
                .andExpect(jsonPath("$.currentFault.faultReportId").value("fr-seed-0913"))
                .andExpect(jsonPath("$.currentFault.faultEvidenceRefs", contains("photo_441", "photo_442")))
                .andExpect(jsonPath("$.replacement.replacedAt").exists())
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_REPORTED')].source", contains("F1")));
    }

    @Test
    @DisplayName("seeded spares cover warehouse, regional store, and technician van")
    void seededReplacementStockCoversEveryLocation() throws Exception {
        expectSeededSpare("WAREHOUSE-CENTRAL", DataSeeder.DEMO_SPARE_ONT_WAREHOUSE);
        expectSeededSpare("REGIONAL-STORE-EAST", DataSeeder.DEMO_SPARE_ONT_REGIONAL);
        expectSeededSpare("VAN-123", DataSeeder.DEMO_SPARE_ONT_VAN);
    }

    @Test
    @DisplayName("seeded fault history keeps a cleared episode under the open fault")
    void seededFaultHistoryKeepsPriorEpisode() throws Exception {
        mvc.perform(get(base + "/resource/installed")
                        .param("serialNumber", "SN910007")
                        .param("faultStatus", "FAULTY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DataSeeder.DEMO_FAULTY_ONT_WITH_HISTORY))
                .andExpect(jsonPath("$[0].fault.faultCode").value("ONT-HW-DEGRADE"))
                .andExpect(jsonPath("$[0].fault.faultCount").value(2))
                .andExpect(jsonPath("$[0].fault.ticketId").value("TT-5104"));

        mvc.perform(get(base + "/resource/" + DataSeeder.DEMO_FAULTY_ONT_WITH_HISTORY + "/faultHistory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventCount").value(3))
                .andExpect(jsonPath("$.currentFault.faultCode").value("ONT-HW-DEGRADE"))
                .andExpect(jsonPath("$.currentFault.faultReportId").value("fr-seed-0940-b"))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_CLEARED')].faultCode",
                        contains("ONT-NO-SYNC")))
                .andExpect(jsonPath("$.events[?(@.eventType == 'FAULT_CLEARED')].source", contains("F2")))
                .andExpect(jsonPath("$.events[?(@.faultReportId == 'fr-seed-0940-a')]").isNotEmpty());
    }

    private void expectSeededSpare(String stockLocation, String id) throws Exception {
        mvc.perform(get(base + "/resource")
                        .param("@type", "PhysicalDevice")
                        .param("partNumber", "ONT-3200")
                        .param("resourceStatus", "Available")
                        .param("faultStatus", "NONE")
                        .param("resourceCharacteristic.stockLocation", stockLocation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + id + "')]").exists());
    }
}
