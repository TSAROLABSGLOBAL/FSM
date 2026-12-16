package com.wfm.integrated.bpmndefinition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class BpmnConditionEvaluatorTest {

    @Test
    void evaluatesEqualityAndBareFlags() {
        assertThat(BpmnConditionEvaluator.matches("${auditRequired == true}", Map.of("auditRequired", true)))
                .isTrue();
        assertThat(BpmnConditionEvaluator.matches("${decision == 'PASS'}", Map.of("decision", "PASS")))
                .isTrue();
        assertThat(BpmnConditionEvaluator.matches("${!skipAudit}", Map.of("skipAudit", false))).isTrue();
        assertThat(BpmnConditionEvaluator.matches("${missing == true}", Map.of())).isFalse();
    }
}
