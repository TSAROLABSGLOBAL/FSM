package com.wfm.integrated.process.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BpmnOrchestrationModeTest {

    @Test
    void from_parsesAliasesAndDefaultsToHybrid() {
        assertThat(BpmnOrchestrationMode.from(null)).isEqualTo(BpmnOrchestrationMode.HYBRID);
        assertThat(BpmnOrchestrationMode.from("blueprint")).isEqualTo(BpmnOrchestrationMode.BLUEPRINT);
        assertThat(BpmnOrchestrationMode.from("FULL")).isEqualTo(BpmnOrchestrationMode.FULL);
        assertThat(BpmnOrchestrationMode.from("hybrid")).isEqualTo(BpmnOrchestrationMode.HYBRID);
    }

    @Test
    void blueprint_skipsWorkersAndGateways() {
        assertThat(BpmnOrchestrationMode.BLUEPRINT.drainServiceTasks()).isFalse();
        assertThat(BpmnOrchestrationMode.BLUEPRINT.evaluateGateways(true)).isFalse();
    }

    @Test
    void hybrid_followsProcessOptIn() {
        assertThat(BpmnOrchestrationMode.HYBRID.drainServiceTasks()).isTrue();
        assertThat(BpmnOrchestrationMode.HYBRID.evaluateGateways(true)).isTrue();
        assertThat(BpmnOrchestrationMode.HYBRID.evaluateGateways(false)).isFalse();
    }

    @Test
    void full_alwaysEvaluatesGateways() {
        assertThat(BpmnOrchestrationMode.FULL.drainServiceTasks()).isTrue();
        assertThat(BpmnOrchestrationMode.FULL.evaluateGateways(false)).isTrue();
    }
}
