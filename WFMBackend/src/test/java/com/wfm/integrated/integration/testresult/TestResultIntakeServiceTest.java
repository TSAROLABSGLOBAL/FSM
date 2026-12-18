package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultSubmissionRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class TestResultIntakeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");
    private static final Duration LATE_THRESHOLD = Duration.ofHours(72);

    private TestResultIdempotencyRegistry registry;
    private TestResultIntakeService service;

    @BeforeEach
    void setUp() {
        registry = new TestResultIdempotencyRegistry();
        service = serviceAt(NOW);
    }

    private TestResultIntakeService serviceAt(Instant instant) {
        return new TestResultIntakeService(registry, Clock.fixed(instant, ZoneOffset.UTC), LATE_THRESHOLD);
    }

    private static TestResultSubmissionRequest request(String externalResultId, String taskId, Instant measuredAt) {
        return new TestResultSubmissionRequest(
                externalResultId,
                "EXFO-TestCloud",
                "wo-1",
                null,
                taskId,
                "OTDR",
                "passed",
                measuredAt.atOffset(ZoneOffset.UTC),
                List.of(),
                null,
                null,
                Map.of());
    }

    @Test
    void accept_withTaskId_isLinked() {
        TestResultAcknowledgement ack = service.accept(request("R-1", "task-1", NOW.minusSeconds(60)), null, "corr-1");

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.LINKED);
        assertThat(ack.resultId()).hasSize(24);
        assertThat(ack.taskId()).isEqualTo("task-1");
        assertThat(ack.workOrderId()).isEqualTo("wo-1");
        assertThat(ack.receivedAt()).isEqualTo(NOW);
        assertThat(ack.correlationId()).isEqualTo("corr-1");
        assertThat(ack.idempotencyKey()).isEqualTo("EXFO-TestCloud:R-1");
        assertThat(ack.message()).isEqualTo(TestResultIntakeService.messageFor(LinkStatus.LINKED));
    }

    @Test
    void accept_withoutTaskId_isPendingTask() {
        TestResultAcknowledgement ack = service.accept(request("R-2", "  ", NOW.minusSeconds(60)), null, null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.PENDING_TASK);
        assertThat(ack.taskId()).isNull();
    }

    @Test
    void accept_measuredBeforeLateWindow_isLate() {
        Instant old = NOW.minus(LATE_THRESHOLD).minusSeconds(1);

        TestResultAcknowledgement ack = service.accept(request("R-3", "task-1", old), null, null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.LATE);
    }

    @Test
    void accept_sameSourceAndExternalId_isDuplicateWithOriginalResultId() {
        TestResultAcknowledgement first = service.accept(request("R-4", "task-1", NOW), null, "corr-a");

        TestResultAcknowledgement second = service.accept(request("R-4", null, NOW), "retry-key", "corr-b");

        assertThat(second.linkStatus()).isEqualTo(LinkStatus.DUPLICATE);
        assertThat(second.resultId()).isEqualTo(first.resultId());
        assertThat(second.taskId()).isEqualTo("task-1");
        assertThat(second.receivedAt()).isEqualTo(first.receivedAt());
        assertThat(second.correlationId()).isEqualTo("corr-b");
        assertThat(second.idempotencyKey()).isEqualTo("retry-key");
    }

    @Test
    void accept_idempotencyKeyReusedForDifferentResult_throwsConflict() {
        service.accept(request("R-5", "task-1", NOW), "key-5", null);

        assertThatThrownBy(() -> service.accept(request("R-6", "task-1", NOW), "key-5", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("key-5");
    }

    @Test
    void accept_afterRetentionExpires_isAcceptedAgain() {
        TestResultAcknowledgement first = service.accept(request("R-7", "task-1", NOW), "key-7", null);
        Instant later = NOW.plus(TestResultIdempotencyRegistry.RETENTION).plusSeconds(1);

        TestResultAcknowledgement again = serviceAt(later).accept(request("R-7", "task-1", later), "key-7", null);

        assertThat(again.linkStatus()).isEqualTo(LinkStatus.LINKED);
        assertThat(again.resultId()).isNotEqualTo(first.resultId());
    }

    @Test
    void accept_measuredAtInFuture_isRejected() {
        Instant future = NOW.plus(TestResultIntakeService.MAX_CLOCK_SKEW).plusSeconds(1);

        assertThatThrownBy(() -> service.accept(request("R-8", "task-1", future), null, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getReason()).contains("measuredAt");
                });
    }

    @Test
    void accept_withinClockSkew_isAccepted() {
        Instant slightlyAhead = NOW.plus(Duration.ofMinutes(2));

        assertThat(service.accept(request("R-9", "task-1", slightlyAhead), null, null).linkStatus())
                .isEqualTo(LinkStatus.LINKED);
    }

    @Test
    void accept_idempotencyKeyTooLong_isRejected() {
        String key = "k".repeat(TestResultIntakeService.MAX_IDEMPOTENCY_KEY_LENGTH + 1);

        assertThatThrownBy(() -> service.accept(request("R-10", "task-1", NOW), key, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Idempotency-Key");
    }

    @Test
    void request_orderReferenceCheck_acceptsEitherId() {
        OffsetDateTime at = NOW.atOffset(ZoneOffset.UTC);
        var withExternal = new TestResultSubmissionRequest(
                "R", "S", null, "OSM-1", null, "OTDR", "passed", at, null, null, null, null);
        var withNeither = new TestResultSubmissionRequest(
                "R", "S", " ", null, null, "OTDR", "passed", at, null, null, null, null);

        assertThat(withExternal.isOrderReferenceProvided()).isTrue();
        assertThat(withNeither.isOrderReferenceProvided()).isFalse();
    }
}
