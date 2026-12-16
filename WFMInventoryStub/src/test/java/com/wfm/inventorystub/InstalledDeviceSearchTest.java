package com.wfm.inventorystub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.inventorystub.config.DataSeeder;
import com.wfm.inventorystub.domain.ResourceEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Filters on GET /resource/installed and the device search endpoints. */
class InstalledDeviceSearchTest extends AbstractInventoryStubTest {

    private static final String INSTALLED_ID = "TEST-SEARCH-ONT-1";
    private static final String SPARE_ID = "TEST-SEARCH-ONT-2";
    private static final String SERIAL = "SNSEARCH0001";
    private static final String MAC = "00:AA:BB:CC:FF:01";
    private static final String CUSTOMER = "CUST-SEARCH-1";
    private static final String PREMISE = "PLACE-CUST-NYC-201";

    @BeforeEach
    void seedFixtures() {
        ResourceEntity installed =
                givenInstalledOnt(INSTALLED_ID, SERIAL, MAC, CUSTOMER, PREMISE);
        installed.setAssetTag("AST-SEARCH-0001");
        resources.save(installed);
        givenSpareOnt(SPARE_ID, "SNSEARCH0002", "WAREHOUSE-CENTRAL");
    }

    @Test
    @DisplayName("finds the in-service device by serial, MAC (any separator) and asset tag")
    void findsDeviceByIdentity() throws Exception {
        expectOnlyMatch("serialNumber", SERIAL);
        expectOnlyMatch("macId", MAC);
        expectOnlyMatch("macId", MAC.replace(":", "-"));
        expectOnlyMatch("macId", MAC.replace(":", ""));
        expectOnlyMatch("assetTag", "AST-SEARCH-0001");
        expectOnlyMatch("q", SERIAL.toLowerCase());
    }

    @Test
    @DisplayName("filters by make/model, location, customer and lifecycle")
    void filtersByAttributes() throws Exception {
        mvc.perform(get(base + "/resource/installed")
                        .param("manufacturer", "nokia")
                        .param("modelNumber", "DJE-24")
                        .param("customerId", CUSTOMER))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(INSTALLED_ID));

        mvc.perform(get(base + "/resource/installed")
                        .param("place", PREMISE)
                        .param("serialNumber", SERIAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(INSTALLED_ID));

        mvc.perform(get(base + "/resource/installed")
                        .param("city", "brooklyn")
                        .param("serialNumber", SERIAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(INSTALLED_ID));

        mvc.perform(get(base + "/resource/installed")
                        .param("lifecycleState", "INSTALLED")
                        .param("category", "ONT")
                        .param("serviceId", "SVC-" + INSTALLED_ID))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"));

        // wrong make: no match
        mvc.perform(get(base + "/resource/installed")
                        .param("serialNumber", SERIAL)
                        .param("manufacturer", "Cisco"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "0"));
    }

    @Test
    @DisplayName("excludes warehouse stock unless installedOnly=false")
    void excludesStockByDefault() throws Exception {
        mvc.perform(get(base + "/resource/installed").param("serialNumber", "SNSEARCH0002"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "0"));

        mvc.perform(get(base + "/resource/installed")
                        .param("serialNumber", "SNSEARCH0002")
                        .param("installedOnly", "false"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(SPARE_ID));
    }

    @Test
    @DisplayName("paginates and reports the full match count in X-TOTAL-COUNT")
    void paginates() throws Exception {
        String total = mvc.perform(get(base + "/resource/installed"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("X-TOTAL-COUNT");
        assertThat(Integer.parseInt(total)).isGreaterThan(1);

        mvc.perform(get(base + "/resource/installed").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(header().string("X-TOTAL-COUNT", total));
    }

    @Test
    @DisplayName("separates healthy from faulty seeded devices via faultStatus")
    void filtersSeededDevicesByFaultStatus() throws Exception {
        mvc.perform(get(base + "/resource/installed")
                        .param("faultStatus", "FAULTY")
                        .param("serialNumber", "SN910002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DataSeeder.DEMO_FAULTY_ONT))
                .andExpect(jsonPath("$[0].lifecycleState").value("FAULTY"))
                .andExpect(jsonPath("$[0].fault.severity").value("CRITICAL"));

        mvc.perform(get(base + "/resource/installed")
                        .param("faultStatus", "NONE")
                        .param("serialNumber", "SN910002"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "0"));

        // seeded asset tags are searchable
        mvc.perform(get(base + "/resource/installed")
                        .param("assetTag", "AST-41650911"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DataSeeder.DEMO_FAULTY_ONT));
    }

    @Test
    @DisplayName("physicalDevice search accepts the new identity and make/model filters")
    void physicalDeviceSearchSupportsNewFilters() throws Exception {
        mvc.perform(get(base + "/physicalDevice")
                        .param("macId", MAC)
                        .param("manufacturer", "Nokia"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(INSTALLED_ID))
                .andExpect(jsonPath("$[0].assetTag").value("AST-SEARCH-0001"));
    }

    private void expectOnlyMatch(String param, String value) throws Exception {
        mvc.perform(get(base + "/resource/installed").param(param, value))
                .andExpect(status().isOk())
                .andExpect(header().string("X-TOTAL-COUNT", "1"))
                .andExpect(jsonPath("$[0].id").value(INSTALLED_ID));
    }
}
