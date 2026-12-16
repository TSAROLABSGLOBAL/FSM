package com.wfm.integrated.process.phase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf697.Tmf697StateMapper;
import org.junit.jupiter.api.Test;

class OperationalPhaseMapperTest {

    @Test
    void fromStatus_mapsPendingToPlanningPending() {
        assertThat(OperationalPhaseMapper.fromStatus("pending"))
                .isEqualTo(OperationalPhase.PLANNING_PENDING);
        assertThat(OperationalPhaseMapper.defaultPhaseForStatus("traveling"))
                .isEqualTo("traveling");
    }

    @Test
    void stubPhases_mapToCoarsePublicStatus() {
        assertThat(OperationalPhaseMapper.toPublicStatus(OperationalPhase.ASSET_RESERVATION_PENDING))
                .isEqualTo("pending");
        assertThat(OperationalPhaseMapper.toPublicStatus(OperationalPhase.EVIDENCE_UPLOADED))
                .isEqualTo("in_progress");
        assertThat(OperationalPhaseMapper.toPublicStatus(OperationalPhase.AI_AUDIT_PENDING))
                .isEqualTo("in_progress");
        assertThat(OperationalPhaseMapper.toPublicStatus(OperationalPhase.EXCEPTION))
                .isEqualTo("failed");
    }

    @Test
    void tmfMapping_collapsesPhasesToCrmVocabulary() {
        assertThat(Tmf697StateMapper.toTmfState("planning_pending")).isEqualTo("acknowledged");
        assertThat(Tmf697StateMapper.toTmfState("assets_reserved")).isEqualTo("acknowledged");
        assertThat(Tmf697StateMapper.toTmfState("ai_audit_pending")).isEqualTo("inProgress");
        assertThat(Tmf697StateMapper.toTmfState("inventory_update_pending")).isEqualTo("inProgress");
        assertThat(Tmf697StateMapper.toTmfState("exception")).isEqualTo("failed");
        assertThat(Tmf697StateMapper.toTmfState("traveling")).isEqualTo("inProgress");
        assertThat(Tmf697StateMapper.toTmfState("in_progress")).isEqualTo("inProgress");
        assertThat(Tmf697StateMapper.toTmfState("completed")).isEqualTo("completed");
    }

    @Test
    void effectivePhase_fallsBackToStatusDerivedDefault() {
        assertThat(OperationalPhaseMapper.effectivePhase(null, "assigned")).isEqualTo("assigned");
        assertThat(OperationalPhaseMapper.effectivePhase("  ", "pending"))
                .isEqualTo("planning_pending");
        assertThat(OperationalPhaseMapper.effectivePhase("evidence_uploaded", "completed"))
                .isEqualTo("evidence_uploaded");
    }

    @Test
    void parse_rejectsUnknownPhase() {
        assertThatThrownBy(() -> OperationalPhase.parse("not_a_phase"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("operational_phase");
    }
}
