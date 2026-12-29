package com.wfm.integrated.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.seed.OperationalSeedData.ServiceProfile;
import com.wfm.integrated.seed.OperationalSeedData.TaskBlueprint;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OperationalSeedDataTest {

    private static final Set<String> NON_TELECOM_MARKERS =
            Set.of("roofing", "plumbing", "hvac", "electrical", "veterinary", "collision", "automotive");

    @Test
    void seededOrders_areTelecomOnlyAndCoverCatalogueWorkTypes() {
        assertThat(OperationalSeedData.orderCount()).isGreaterThanOrEqualTo(16);

        Set<String> orderTypes = new java.util.LinkedHashSet<>();
        for (int orderIndex = 1; orderIndex <= OperationalSeedData.orderCount(); orderIndex++) {
            ServiceProfile profile = OperationalSeedData.profileForOrder(orderIndex);
            orderTypes.add(profile.orderType());

            String haystack =
                    (profile.category()
                                    + " "
                                    + profile.serviceType()
                                    + " "
                                    + profile.orderType()
                                    + " "
                                    + profile.descriptionTemplate())
                            .toLowerCase(Locale.ROOT);
            assertThat(NON_TELECOM_MARKERS).noneMatch(haystack::contains);

            List<TaskBlueprint> tasks = OperationalSeedData.blueprintsForProfile(profile);
            assertThat(tasks).isNotEmpty();
            assertThat(tasks)
                    .allSatisfy(
                            task ->
                                    assertThat(task.requiredSkills())
                                            .noneMatch(
                                                    skill ->
                                                            NON_TELECOM_MARKERS.contains(
                                                                    skill.toLowerCase(Locale.ROOT))));
        }

        assertThat(orderTypes)
                .contains(
                        "fiber:feasibility",
                        "fiber:installation",
                        "fiber:maintenance",
                        "fiber:equipment_replacement");
    }

    @Test
    void demoFiberOrder_keepsAiVisionWorkOrderAndOntTask() {
        ServiceProfile demo = OperationalSeedData.profileForOrder(OperationalSeedData.DEMO_FIBER_ORDER_INDEX);

        assertThat(OperationalSeedData.externalId(demo, OperationalSeedData.DEMO_FIBER_ORDER_INDEX))
                .isEqualTo("WFM-FIBR-2025-0008");
        assertThat(demo.processId()).isEqualTo(OperationalSeedData.FIBER_PROCESS_ID);
        assertThat(OperationalSeedData.blueprintsForProfile(demo))
                .extracting(TaskBlueprint::taskDefinitionId)
                .containsExactly("feasibility-step-1", "feasibility-step-2", "feasibility-step-3");
    }

    @Test
    void processRules_areTelecomOnly() {
        assertThat(OperationalSeedData.processRules())
                .isNotEmpty()
                .allSatisfy(
                        rule -> {
                            String orderType = String.valueOf(rule.get("order_type")).toLowerCase(Locale.ROOT);
                            assertThat(orderType).startsWith("fiber:");
                            assertThat(NON_TELECOM_MARKERS).noneMatch(orderType::contains);
                        });
    }
}
