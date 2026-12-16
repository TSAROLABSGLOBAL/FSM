package com.wfm.integrated.integration.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocumentNomenclatureValidatorTest {

    @Test
    void matches_approvedSuffixPattern() {
        DocumentNomenclatureValidator validator =
                new DocumentNomenclatureValidator(
                        true, "{workOrderId}_{taskId}_{docType}_v{n}_approved");
        NomenclatureContext ctx = new NomenclatureContext("WO-1", "t1", "planning");

        assertThat(
                        validator.matches(
                                "WO-1_t1_planning_v2_approved.pdf", ctx))
                .isTrue();
        assertThat(validator.matches("WO-1_t1_planning_v2.pdf", ctx)).isFalse();
        assertThat(validator.matches("OTHER_t1_planning_v1_approved", ctx)).isFalse();
    }

    @Test
    void defaultPattern_requiresApprovedSuffix() {
        DocumentNomenclatureValidator validator =
                new DocumentNomenclatureValidator(true, null);
        assertThat(validator.patternTemplate())
                .isEqualTo(DocumentNomenclatureValidator.DEFAULT_PATTERN);
        NomenclatureContext ctx = new NomenclatureContext("WO-1", "t1", "planning");
        assertThat(validator.matches("WO-1_t1_planning_v1_approved.pdf", ctx)).isTrue();
        assertThat(validator.matches("WO-1_t1_planning_v1.pdf", ctx)).isFalse();
    }

    @Test
    void disabled_allowsAnyName() {
        DocumentNomenclatureValidator validator =
                new DocumentNomenclatureValidator(
                        false, "{workOrderId}_{taskId}_{docType}_v{n}_approved");
        assertThat(
                        validator.matches(
                                "anything.pdf", new NomenclatureContext("WO-1", "t1", "planning")))
                .isTrue();
    }
}
