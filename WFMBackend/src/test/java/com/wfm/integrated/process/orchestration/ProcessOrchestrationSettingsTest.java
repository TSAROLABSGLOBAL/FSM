package com.wfm.integrated.process.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ProcessOrchestrationSettingsTest {

    @Test
    void xmlPropertiesOverrideMetadata() {
        ProcessOrchestrationSettings settings =
                ProcessOrchestrationSettings.from(
                        Map.of("wfm.taskMaterialization", "on_activation", "wfm.vision", "false"),
                        Map.of("orchestration", Map.of("vision", true, "autoAssign", true)));

        assertThat(settings.materializeOnActivation()).isTrue();
        assertThat(settings.vision()).isFalse();
        assertThat(settings.autoAssign()).isTrue();
    }

    @Test
    void missingFlagsDeferToEnvironment() {
        ProcessOrchestrationSettings settings = ProcessOrchestrationSettings.defaults();
        assertThat(settings.allows(settings.evidenceAudit(), true)).isTrue();
        assertThat(settings.allows(settings.evidenceAudit(), false)).isFalse();
        assertThat(settings.allows(false, true)).isFalse();
        assertThat(settings.shouldAutoAssign(true)).isTrue();
        assertThat(settings.enforceTaskSequence()).isTrue();
    }

    @Test
    void evaluateGatewayConditions_defaultsTrueForOnActivation() {
        ProcessOrchestrationSettings settings =
                ProcessOrchestrationSettings.fromMap(Map.of("taskMaterialization", "on_activation"));
        assertThat(settings.shouldEvaluateGatewayConditions()).isTrue();

        ProcessOrchestrationSettings off =
                ProcessOrchestrationSettings.fromMap(
                        Map.of(
                                "taskMaterialization",
                                "on_activation",
                                "evaluateGatewayConditions",
                                false));
        assertThat(off.shouldEvaluateGatewayConditions()).isFalse();
    }

    @Test
    void applyEngineVariables_setsSkipPathFlagsAndEvalKey() {
        ProcessOrchestrationSettings settings =
                ProcessOrchestrationSettings.fromMap(
                        Map.of(
                                "taskMaterialization",
                                "on_activation",
                                "evidenceAudit",
                                true,
                                "vision",
                                false));
        Map<String, Object> vars = settings.applyEngineVariables(Map.of("orderId", "o1"), false);
        assertThat(vars.get("auditEnabled")).isEqualTo(true);
        assertThat(vars.get("auditRequired")).isEqualTo(true);
        assertThat(vars.get("visionEnabled")).isEqualTo(false);
        assertThat(vars.get(ProcessOrchestrationSettings.EVALUATE_GATEWAY_CONDITIONS_KEY))
                .isEqualTo(true);
        assertThat(vars.get("orderId")).isEqualTo("o1");
    }

    @Test
    void applyEngineVariables_canDisableGatewayEval() {
        ProcessOrchestrationSettings settings =
                ProcessOrchestrationSettings.fromMap(Map.of("taskMaterialization", "on_activation"));
        Map<String, Object> vars = settings.applyEngineVariables(Map.of(), false, false);
        assertThat(vars).doesNotContainKey(ProcessOrchestrationSettings.EVALUATE_GATEWAY_CONDITIONS_KEY);
    }
}
