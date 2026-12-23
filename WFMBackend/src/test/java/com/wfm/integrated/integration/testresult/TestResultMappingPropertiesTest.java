package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.integration.testresult.TestResultMappingProperties.Mapping;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class TestResultMappingPropertiesTest {

    private static TestResultMappingProperties properties(Mapping... mappings) {
        return new TestResultMappingProperties(Arrays.asList(mappings), null);
    }

    @Test
    void find_matchesCaseInsensitivelyAndTrims() {
        TestResultMappingProperties properties =
                properties(new Mapping(" optical_power ", " fiber_acceptance_test ", " optical_power "));

        assertThat(properties.find("OPTICAL_POWER"))
                .contains(new Mapping("optical_power", "fiber_acceptance_test", "optical_power"));
        assertThat(properties.find("otdr")).isEmpty();
        assertThat(properties.find(" ")).isEmpty();
        assertThat(properties.find(null)).isEmpty();
    }

    @Test
    void forTaskDefinition_returnsAllMappingsOfThatDefinition() {
        TestResultMappingProperties properties = properties(
                new Mapping("OTDR", "fiber_acceptance_test", "otdr"),
                new Mapping("SPEED_TEST", "activate_service", "speed_test"),
                new Mapping("optical_power", "fiber_acceptance_test", "optical_power"));

        assertThat(properties.forTaskDefinition("fiber_acceptance_test"))
                .extracting(Mapping::testType)
                .containsExactly("OTDR", "optical_power");
        assertThat(properties.forTaskDefinition("install_ont")).isEmpty();
        assertThat(properties.forTaskDefinition(null)).isEmpty();
        assertThat(properties.testTypes()).containsExactly("OTDR", "SPEED_TEST", "optical_power");
    }

    @Test
    void duplicateTestTypeIgnoringCase_isRejected() {
        assertThatThrownBy(() -> properties(
                        new Mapping("OTDR", "fiber_acceptance_test", "otdr"),
                        new Mapping("otdr", "install_ont", "otdr")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'otdr' is mapped more than once");
    }

    @Test
    void incompleteMapping_isRejectedWithIndex() {
        assertThatThrownBy(() -> properties(
                        new Mapping("OTDR", "fiber_acceptance_test", "otdr"),
                        new Mapping("OLTS", " ", "olts")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mappings[1]");
    }

    @Test
    void closedStatuses_defaultAndNormalized() {
        assertThat(properties().closedTaskStatuses())
                .containsExactlyElementsOf(TestResultMappingProperties.DEFAULT_CLOSED_TASK_STATUSES);
        assertThat(properties().isClosed("Completed")).isTrue();
        assertThat(properties().isClosed("in_progress")).isFalse();
        assertThat(properties().isClosed(null)).isFalse();

        TestResultMappingProperties custom = new TestResultMappingProperties(List.of(), List.of(" DONE ", ""));
        assertThat(custom.isClosed("done")).isTrue();
        assertThat(custom.isClosed("completed")).isFalse();
    }

    @Test
    void bindsFromRelaxedProperties() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource();
        source.put("wfm.integration.test-results.mappings[0].test-type", "optical_power");
        source.put("wfm.integration.test-results.mappings[0].task-definition-id", "fiber_acceptance_test");
        source.put("wfm.integration.test-results.mappings[0].evidence-slot", "optical_power");
        source.put("wfm.integration.test-results.closed-task-statuses", "completed,closed");

        TestResultMappingProperties bound = new Binder(source)
                .bind("wfm.integration.test-results", TestResultMappingProperties.class)
                .get();

        assertThat(bound.find("optical_power"))
                .contains(new Mapping("optical_power", "fiber_acceptance_test", "optical_power"));
        assertThat(bound.closedTaskStatuses()).containsExactly("completed", "closed");
    }
}
