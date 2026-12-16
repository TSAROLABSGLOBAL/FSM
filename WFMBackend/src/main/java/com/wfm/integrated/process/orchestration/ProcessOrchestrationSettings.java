package com.wfm.integrated.process.orchestration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Per-process orchestration flags. Source of truth is the BPMN definition (XML
 * {@code extensionElements} properties, overlaid by definition {@code metadata.orchestration}).
 *
 * <p>Null boxed flags mean "defer to existing environment / request behaviour" so current
 * processes keep working until a business opts in via BPMN.
 */
public record ProcessOrchestrationSettings(
        TaskMaterialization taskMaterialization,
        Boolean autoAssign,
        Boolean vision,
        Boolean evidenceAudit,
        Boolean inventorySync,
        Boolean closure,
        Boolean enforceSequence,
        Boolean evaluateGatewayConditions) {

    public static final String EXECUTION_KEY = "orchestration";
    public static final String PENDING_BLUEPRINTS_KEY = "pending_task_blueprints";
    public static final String AUTO_ASSIGN_EFFECTIVE_KEY = "auto_assign";
    public static final String EVALUATE_GATEWAY_CONDITIONS_KEY = "evaluate_gateway_conditions";

    public enum TaskMaterialization {
        ON_START,
        ON_ACTIVATION
    }

    public static ProcessOrchestrationSettings defaults() {
        return new ProcessOrchestrationSettings(
                TaskMaterialization.ON_START, null, null, null, null, null, null, null);
    }

    /** When true (or unset with on_activation), embedded/Spiff payloads request condition eval. */
    public boolean shouldEvaluateGatewayConditions() {
        if (evaluateGatewayConditions != null) {
            return evaluateGatewayConditions;
        }
        return materializeOnActivation();
    }

    public ProcessOrchestrationSettings {
        if (taskMaterialization == null) {
            taskMaterialization = TaskMaterialization.ON_START;
        }
    }

    public boolean materializeOnActivation() {
        return taskMaterialization == TaskMaterialization.ON_ACTIVATION;
    }

    public boolean shouldAutoAssign(boolean requestFlag) {
        return autoAssign != null ? autoAssign : requestFlag;
    }

    public boolean enforceTaskSequence() {
        return enforceSequence == null || enforceSequence;
    }

    /** Process {@code false} always skips; otherwise keep the environment fallback. */
    public boolean allows(Boolean flag, boolean environmentFallback) {
        if (Boolean.FALSE.equals(flag)) {
            return false;
        }
        if (Boolean.TRUE.equals(flag)) {
            return true;
        }
        return environmentFallback;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("taskMaterialization", taskMaterialization.name().toLowerCase(Locale.ROOT));
        putIfPresent(map, "autoAssign", autoAssign);
        putIfPresent(map, "vision", vision);
        putIfPresent(map, "evidenceAudit", evidenceAudit);
        putIfPresent(map, "inventorySync", inventorySync);
        putIfPresent(map, "closure", closure);
        putIfPresent(map, "enforceSequence", enforceSequence);
        putIfPresent(map, "evaluateGatewayConditions", evaluateGatewayConditions);
        return map;
    }

    /**
     * XML process properties win over definition metadata so the diagram is source of truth.
     * Metadata is used when the XML does not set a given key (designer convenience).
     */
    public static ProcessOrchestrationSettings from(
            Map<String, String> xmlProperties, Map<String, Object> definitionMetadata) {
        Map<String, Object> merged = new LinkedHashMap<>();
        merged.putAll(orchestrationFromMetadata(definitionMetadata));
        if (xmlProperties != null) {
            xmlProperties.forEach((k, v) -> merged.put(normalizeKey(k), v));
        }
        return fromMap(merged);
    }

    public static ProcessOrchestrationSettings fromStored(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            Map<String, Object> copied = new LinkedHashMap<>();
            map.forEach((k, v) -> copied.put(String.valueOf(k), v));
            return fromMap(copied);
        }
        return defaults();
    }

    public static ProcessOrchestrationSettings fromMap(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return defaults();
        }
        return new ProcessOrchestrationSettings(
                parseMaterialization(first(raw, "taskMaterialization", "task_materialization")),
                parseBoolean(first(raw, "autoAssign", "auto_assign")),
                parseBoolean(first(raw, "vision")),
                parseBoolean(first(raw, "evidenceAudit", "evidence_audit")),
                parseBoolean(first(raw, "inventorySync", "inventory_sync")),
                parseBoolean(first(raw, "closure")),
                parseBoolean(first(raw, "enforceSequence", "enforce_sequence")),
                parseBoolean(
                        first(
                                raw,
                                "evaluateGatewayConditions",
                                "evaluate_gateway_conditions",
                                "evaluateGateways")));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> orchestrationFromMetadata(Map<String, Object> metadata) {
        if (metadata == null) {
            return Map.of();
        }
        Object nested = metadata.get("orchestration");
        if (nested instanceof Map<?, ?> map) {
            Map<String, Object> copied = new LinkedHashMap<>();
            map.forEach((k, v) -> copied.put(normalizeKey(String.valueOf(k)), v));
            return copied;
        }
        Map<String, Object> copied = new LinkedHashMap<>();
        for (String key :
                new String[] {
                    "taskMaterialization",
                    "task_materialization",
                    "autoAssign",
                    "auto_assign",
                    "vision",
                    "evidenceAudit",
                    "evidence_audit",
                    "inventorySync",
                    "inventory_sync",
                    "closure",
                    "enforceSequence",
                    "enforce_sequence",
                    "evaluateGatewayConditions",
                    "evaluate_gateway_conditions"
                }) {
            if (metadata.containsKey(key)) {
                copied.put(normalizeKey(key), metadata.get(key));
            }
        }
        return copied;
    }

    private static String normalizeKey(String key) {
        if (key == null) {
            return "";
        }
        String stripped = key.strip();
        if (stripped.regionMatches(true, 0, "wfm.", 0, 4)) {
            stripped = stripped.substring(4);
        }
        return switch (stripped.toLowerCase(Locale.ROOT).replace("-", "_")) {
            case "taskmaterialization", "task_materialization" -> "taskMaterialization";
            case "autoassign", "auto_assign" -> "autoAssign";
            case "vision" -> "vision";
            case "evidenceaudit", "evidence_audit" -> "evidenceAudit";
            case "inventorysync", "inventory_sync" -> "inventorySync";
            case "closure" -> "closure";
            case "enforcesequence", "enforce_sequence" -> "enforceSequence";
            case "evaluategatewayconditions",
                    "evaluate_gateway_conditions",
                    "evaluategateways" -> "evaluateGatewayConditions";
            default -> stripped;
        };
    }

    private static Object first(Map<String, Object> raw, String... keys) {
        for (String key : keys) {
            if (raw.containsKey(key) && raw.get(key) != null) {
                return raw.get(key);
            }
        }
        return null;
    }

    private static TaskMaterialization parseMaterialization(Object value) {
        if (value == null) {
            return TaskMaterialization.ON_START;
        }
        String text = String.valueOf(value).trim().toLowerCase(Locale.ROOT).replace("-", "_");
        if (text.equals("on_activation") || text.equals("dynamic") || text.equals("activation")) {
            return TaskMaterialization.ON_ACTIVATION;
        }
        return TaskMaterialization.ON_START;
    }

    private static Boolean parseBoolean(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        String text = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return null;
        }
        if (text.equals("true") || text.equals("yes") || text.equals("1")) {
            return true;
        }
        if (text.equals("false") || text.equals("no") || text.equals("0")) {
            return false;
        }
        return null;
    }

    /** Injects gateway / skip-path variables for the BPMN engine. */
    public Map<String, Object> applyEngineVariables(
            Map<String, Object> base, boolean evidenceAuditEnvFallback) {
        return applyEngineVariables(base, evidenceAuditEnvFallback, shouldEvaluateGatewayConditions());
    }

    public Map<String, Object> applyEngineVariables(
            Map<String, Object> base, boolean evidenceAuditEnvFallback, boolean evaluateGateways) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (base != null) {
            out.putAll(base);
        }
        boolean auditOn = allows(evidenceAudit, evidenceAuditEnvFallback);
        boolean visionOn = allows(vision, true);
        boolean inventoryOn = allows(inventorySync, true);
        boolean closureOn = allows(closure, true);
        out.putIfAbsent("auditEnabled", auditOn);
        out.putIfAbsent("auditRequired", auditOn);
        out.putIfAbsent("visionEnabled", visionOn);
        out.putIfAbsent("inventoryEnabled", inventoryOn);
        out.putIfAbsent("closureEnabled", closureOn);
        if (evaluateGateways) {
            out.put(EVALUATE_GATEWAY_CONDITIONS_KEY, true);
        }
        return out;
    }

    private static void putIfPresent(Map<String, Object> map, String key, Boolean value) {
        if (value != null) {
            map.put(key, value);
        }
    }
}
