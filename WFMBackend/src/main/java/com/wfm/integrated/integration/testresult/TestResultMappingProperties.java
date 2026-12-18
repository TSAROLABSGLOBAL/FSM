package com.wfm.integrated.integration.testresult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Maps the {@code testType} sent by external test systems to the WFM task definition (BPMN
 * user-task id, {@code task_instances.task_definition_id}) the result belongs to and the evidence
 * slot it fills on that task. Only mapped test types are accepted; matching is case-insensitive and
 * the configured spelling is stored.
 *
 * <pre>
 * wfm.integration.test-results:
 *   mappings:
 *     - test-type: optical_power
 *       task-definition-id: fiber_acceptance_test
 *       evidence-slot: optical_power
 *   closed-task-statuses: [completed, closed, cancelled, failed, waived]
 * </pre>
 */
@ConfigurationProperties(prefix = "wfm.integration.test-results")
public record TestResultMappingProperties(List<Mapping> mappings, List<String> closedTaskStatuses) {

    static final List<String> DEFAULT_CLOSED_TASK_STATUSES =
            List.of("completed", "closed", "cancelled", "failed", "waived");

    public TestResultMappingProperties {
        List<Mapping> normalized = new ArrayList<>();
        Map<String, Mapping> byType = new LinkedHashMap<>();
        List<Mapping> configured = mappings == null ? List.of() : mappings;
        for (int i = 0; i < configured.size(); i++) {
            Mapping mapping = configured.get(i);
            if (mapping == null
                    || isBlank(mapping.testType())
                    || isBlank(mapping.taskDefinitionId())
                    || isBlank(mapping.evidenceSlot())) {
                throw new IllegalArgumentException(
                        "wfm.integration.test-results.mappings[%d]: test-type, task-definition-id and evidence-slot are required"
                                .formatted(i));
            }
            Mapping trimmed = new Mapping(
                    mapping.testType().trim(), mapping.taskDefinitionId().trim(), mapping.evidenceSlot().trim());
            Mapping clash = byType.putIfAbsent(key(trimmed.testType()), trimmed);
            if (clash != null) {
                throw new IllegalArgumentException(
                        "wfm.integration.test-results.mappings: test-type '%s' is mapped more than once"
                                .formatted(trimmed.testType()));
            }
            normalized.add(trimmed);
        }
        mappings = List.copyOf(normalized);
        closedTaskStatuses = closedTaskStatuses == null || closedTaskStatuses.isEmpty()
                ? DEFAULT_CLOSED_TASK_STATUSES
                : closedTaskStatuses.stream()
                        .filter(status -> !isBlank(status))
                        .map(status -> status.trim().toLowerCase(Locale.ROOT))
                        .distinct()
                        .toList();
    }

    /** The mapping for an incoming test type, matched case-insensitively. */
    public Optional<Mapping> find(String testType) {
        if (isBlank(testType)) {
            return Optional.empty();
        }
        String wanted = key(testType);
        return mappings.stream().filter(m -> key(m.testType()).equals(wanted)).findFirst();
    }

    /** Mappings whose results belong on tasks of the given definition. */
    public List<Mapping> forTaskDefinition(String taskDefinitionId) {
        if (isBlank(taskDefinitionId)) {
            return List.of();
        }
        return mappings.stream()
                .filter(m -> m.taskDefinitionId().equals(taskDefinitionId.trim()))
                .toList();
    }

    public List<String> testTypes() {
        return mappings.stream().map(Mapping::testType).toList();
    }

    /** True when a task in this status can no longer take new results. */
    public boolean isClosed(String taskStatus) {
        return taskStatus != null && closedTaskStatuses.contains(taskStatus.trim().toLowerCase(Locale.ROOT));
    }

    private static String key(String testType) {
        return testType.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** One external test type routed to a WFM task definition and evidence slot. */
    public record Mapping(String testType, String taskDefinitionId, String evidenceSlot) {}
}
