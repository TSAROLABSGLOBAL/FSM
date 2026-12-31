package com.wfm.integrated.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.seed.OperationalSeedData.ServiceProfile;
import org.junit.jupiter.api.Test;

class OperationalSeedDataTest {

    @Test
    void allDataset_keepsMultiIndustryOrders() {
        assertThat(OperationalSeedData.orderCount()).isEqualTo(10);
        assertThat(OperationalSeedData.profileForOrder(1).orderType()).isEqualTo("roofing:inspection_repair");
        assertThat(OperationalSeedData.profileForOrder(4).orderType()).isEqualTo("plumbing:service_repair");
        assertThat(OperationalSeedData.profileForOrder(8).processId())
                .isEqualTo(OperationalSeedData.FIBER_PROCESS_ID);
        ServiceProfile fiber = OperationalSeedData.profileForOrder(8);
        assertThat(OperationalSeedData.externalId(fiber, 8)).isEqualTo("WFM-FIBR-2025-0008");
    }

    @Test
    void runtimeBlueprintMaps_includeAllAndTelecomProcesses() {
        assertThat(OperationalSeedData.runtimeBlueprintMaps("roofing_inspection_repair")).isNotEmpty();
        assertThat(OperationalSeedData.runtimeBlueprintMaps("fsm_activity_routed")).isNotEmpty();
        assertThat(OperationalSeedData.runtimeBlueprintMaps("fiber_equipment_replacement")).isNotEmpty();
    }
}
