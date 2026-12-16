package com.wfm.inventorystub;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Guards the endpoints that existed before the replacement workflow: the search / reserve /
 * install / release flow WFM Backend already depends on must behave exactly as before.
 */
class ExistingApiRegressionTest extends AbstractInventoryStubTest {

    @Test
    @DisplayName("physicalDevice search keeps its filters, count header and payload shape")
    void physicalDeviceSearchUnchanged() throws Exception {
        mvc.perform(get(base + "/physicalDevice")
                        .param("partNumber", "ONT-3200")
                        .param("resourceStatus", "Available"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-TOTAL-COUNT"))
                .andExpect(jsonPath("$.length()").value(greaterThan(0)))
                .andExpect(jsonPath("$[*].resourceStatus").value(everyItem(is("Available"))))
                .andExpect(jsonPath("$[*].['@type']").value(everyItem(is("PhysicalDevice"))));
    }

    @Test
    @DisplayName("healthy stock is returned without the new fault/replacement objects")
    void healthyResourcePayloadHasNoWorkflowFields() throws Exception {
        mvc.perform(get(base + "/physicalDevice/4-1650004"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("4-1650004"))
                .andExpect(jsonPath("$.partNumber").value("ONT-3200"))
                .andExpect(jsonPath("$.serialNumber").value("SN123456"))
                .andExpect(jsonPath("$.resourceStatus").value("Available"))
                .andExpect(jsonPath("$.href").value(base + "/resource/4-1650004"))
                .andExpect(jsonPath("$.fault").doesNotExist())
                .andExpect(jsonPath("$.replacement").doesNotExist())
                .andExpect(jsonPath("$.disposition").doesNotExist());
    }

    @Test
    @DisplayName("unknown resource still returns 404")
    void unknownResourceIsNotFound() throws Exception {
        mvc.perform(get(base + "/resource/NO-SUCH-DEVICE"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("reserve → confirm → install → uninstall → release still works")
    void reservationLifecycleUnchanged() throws Exception {
        String reservation = "WFM-test-ORD-REG-1-TASK-1";
        String deviceId = "4-1650006";

        mvc.perform(post(base + "/resourceReservation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "reservationNumber": "%s",
                                  "reservedForType": "Order",
                                  "reservedFor": "ORD-REG-1",
                                  "resources": [ { "resourceId": "%s", "@type": "PhysicalDevice" } ]
                                }""".formatted(reservation, deviceId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservationNumber").value(reservation));

        mvc.perform(get(base + "/resourceReservation/" + reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("RESERVED"));

        mvc.perform(post(base + "/resourceReservation/" + reservation + "/installResource")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceId\":\"" + deviceId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Installed"))
                .andExpect(jsonPath("$.lifecycleState").value("INSTALLED"));

        mvc.perform(post(base + "/resourceReservation/" + reservation + "/uninstallResource")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceId\":\"" + deviceId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Reserved"));

        mvc.perform(post(base + "/resourceReservation/unreserveResources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[ { \"id\": \"" + deviceId + "\" } ]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        mvc.perform(get(base + "/resource/" + deviceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceStatus").value("Available"));

        mvc.perform(delete(base + "/resourceReservation/" + reservation))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("reserving an already reserved device still returns 409")
    void reserveConflictUnchanged() throws Exception {
        mvc.perform(post(base + "/resourceReservation/WFM-test-ORD-REG-2-TASK-1/reserveResource")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceId\":\"4-1650500\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("C1 confirm/consume patch still marks a device installed")
    void confirmInstallPatchUnchanged() throws Exception {
        mvc.perform(patch(base + "/physicalDevice/4-1650007")
                        .contentType(MediaType.valueOf("application/merge-patch+json"))
                        .content("{\"lifecycleState\":\"INSTALLED\",\"lifecycleSubState\":\"ASSIGNED\","
                                + "\"customerId\":\"CUST-REG-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lifecycleState").value("INSTALLED"))
                .andExpect(jsonPath("$.lifecycleSubState").value("ASSIGNED"))
                .andExpect(jsonPath("$.customerId").value("CUST-REG-1"));
    }

    @Test
    @DisplayName("C3 consumable stock reduction still works")
    void consumableQuantityPatchUnchanged() throws Exception {
        mvc.perform(patch(base + "/resource/4-1650220")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceCharacteristic\":{\"availableQuantity\":\"850\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceCharacteristic[?(@.name == 'availableQuantity')].value")
                        .exists());
    }

    @Test
    @DisplayName("place-based nearby search still works")
    void nearbySearchUnchanged() throws Exception {
        mvc.perform(get(base + "/resource/nearby")
                        .param("lat", "41.8781")
                        .param("lng", "-87.6298")
                        .param("radiusKm", "25")
                        .param("@type", "PhysicalDevice"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-TOTAL-COUNT"))
                .andExpect(jsonPath("$[0].distanceKm").exists())
                .andExpect(jsonPath("$[0].resource.id").exists())
                .andExpect(jsonPath("$[0].place.id").exists());
    }

    @Test
    @DisplayName("the AI Vision demo reservation is still seeded")
    void visionDemoReservationUnchanged() throws Exception {
        mvc.perform(get(base + "/resourceReservation/resource/id/4-1650008"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservedFor").value("WFM-FIBR-2025-0008"));

        mvc.perform(get(base + "/physicalDevice/4-1650008"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serialNumber").value("41444"))
                .andExpect(jsonPath("$.resourceStatus").value("Reserved"));
    }
}
