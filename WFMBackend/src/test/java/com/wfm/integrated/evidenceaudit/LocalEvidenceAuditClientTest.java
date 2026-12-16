package com.wfm.integrated.evidenceaudit;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.web.dto.DecisionReportDto;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LocalEvidenceAuditClientTest {

    @Test
    void mapsPass() {
        var result =
                LocalEvidenceAuditClient.map(
                        new TaskEvaluationResponse(
                                "t1",
                                "def",
                                "Install",
                                true,
                                true,
                                "ok",
                                List.of(),
                                List.of(),
                                new DecisionReportDto(List.of(), List.of(), List.of()),
                                false,
                                95,
                                null));
        assertThat(result.decision()).isEqualTo(EvidenceAuditDecision.PASS);
        assertThat(result.canComplete()).isTrue();
    }

    @Test
    void mapsSupervisorReviewToLowConfidence() {
        var result =
                LocalEvidenceAuditClient.map(
                        new TaskEvaluationResponse(
                                "t1",
                                "def",
                                "Install",
                                true,
                                false,
                                "Supervisor review required",
                                List.of(),
                                List.of(),
                                new DecisionReportDto(List.of(), List.of(), List.of("warn")),
                                true,
                                40,
                                null));
        assertThat(result.decision()).isEqualTo(EvidenceAuditDecision.LOW_CONFIDENCE);
        assertThat(result.requiresSupervisorReview()).isTrue();
    }

    @Test
    void mapsHardFail() {
        var result =
                LocalEvidenceAuditClient.map(
                        new TaskEvaluationResponse(
                                "t1",
                                "def",
                                "Install",
                                false,
                                false,
                                "blocking fail",
                                List.of(),
                                List.of(),
                                new DecisionReportDto(List.of(), List.of("x"), List.of()),
                                false,
                                10,
                                null));
        assertThat(result.decision()).isEqualTo(EvidenceAuditDecision.FAIL);
    }

    @Test
    void httpMapper_mapsSupervisorReviewAlias() {
        var result =
                HttpEvidenceAuditClient.mapBody(
                        Map.of(
                                "decision", "SUPERVISOR_REVIEW",
                                "message", "low conf",
                                "confidenceScore", 33));
        assertThat(result.decision()).isEqualTo(EvidenceAuditDecision.LOW_CONFIDENCE);
        assertThat(result.confidenceScore()).isEqualTo(33);
    }

    @Test
    void noop_autoPasses() {
        assertThat(new NoOpEvidenceAuditClient().audit("t1", "default").decision())
                .isEqualTo(EvidenceAuditDecision.PASS);
    }
}
