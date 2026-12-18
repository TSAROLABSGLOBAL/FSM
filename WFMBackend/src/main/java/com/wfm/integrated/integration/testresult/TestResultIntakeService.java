package com.wfm.integrated.integration.testresult;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultSubmissionRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Accepts external test results and classifies their {@link LinkStatus}. Results are not persisted
 * or attached to tasks here; {@code linked} means the submitter supplied a task reference.
 */
@Service
public class TestResultIntakeService {

    private static final Logger log = LoggerFactory.getLogger(TestResultIntakeService.class);

    static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);
    static final int MAX_IDEMPOTENCY_KEY_LENGTH = 255;

    private final TestResultIdempotencyRegistry registry;
    private final Clock clock;
    private final Duration lateThreshold;

    @Autowired
    public TestResultIntakeService(
            TestResultIdempotencyRegistry registry,
            @Value("${wfm.integration.test-results.late-threshold:PT72H}") Duration lateThreshold) {
        this(registry, Clock.systemUTC(), lateThreshold);
    }

    TestResultIntakeService(TestResultIdempotencyRegistry registry, Clock clock, Duration lateThreshold) {
        this.registry = registry;
        this.clock = clock;
        this.lateThreshold = lateThreshold;
    }

    public TestResultAcknowledgement accept(
            TestResultSubmissionRequest request, String idempotencyKey, String correlationId) {
        Instant now = clock.instant();
        String headerKey = normalizeIdempotencyKey(idempotencyKey);
        Instant measuredAt = request.measuredAt().toInstant();
        if (measuredAt.isAfter(now.plus(MAX_CLOCK_SKEW))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "measuredAt must not be in the future");
        }

        String naturalKey =
                TestResultIdempotencyRegistry.naturalKey(request.sourceSystem(), request.externalResultId());
        String effectiveKey = headerKey != null ? headerKey : naturalKey;
        LinkStatus linkStatus = classify(request, measuredAt, now);
        TestResultAcknowledgement candidate = new TestResultAcknowledgement(
                IdGenerator.newId(),
                request.externalResultId(),
                request.sourceSystem(),
                blankToNull(request.workOrderId()),
                blankToNull(request.externalOrderId()),
                blankToNull(request.taskId()),
                linkStatus,
                now,
                correlationId,
                effectiveKey,
                messageFor(linkStatus));

        Optional<TestResultAcknowledgement> previous =
                registry.registerOrFindPrevious(naturalKey, headerKey, candidate, now);
        if (previous.isPresent()) {
            TestResultAcknowledgement original = previous.get();
            log.info(
                    "Duplicate test result source={} externalResultId={} resultId={}",
                    request.sourceSystem(),
                    request.externalResultId(),
                    original.resultId());
            return new TestResultAcknowledgement(
                    original.resultId(),
                    original.externalResultId(),
                    original.sourceSystem(),
                    original.workOrderId(),
                    original.externalOrderId(),
                    original.taskId(),
                    LinkStatus.DUPLICATE,
                    original.receivedAt(),
                    correlationId,
                    effectiveKey,
                    messageFor(LinkStatus.DUPLICATE));
        }
        log.info(
                "Accepted test result source={} externalResultId={} testType={} status={} linkStatus={} resultId={}",
                request.sourceSystem(),
                request.externalResultId(),
                request.testType(),
                request.status(),
                linkStatus.value(),
                candidate.resultId());
        return candidate;
    }

    private LinkStatus classify(TestResultSubmissionRequest request, Instant measuredAt, Instant now) {
        if (measuredAt.isBefore(now.minus(lateThreshold))) {
            return LinkStatus.LATE;
        }
        return blankToNull(request.taskId()) != null ? LinkStatus.LINKED : LinkStatus.PENDING_TASK;
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        String key = blankToNull(idempotencyKey);
        if (key != null && key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be at most %d characters".formatted(MAX_IDEMPOTENCY_KEY_LENGTH));
        }
        return key;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String messageFor(LinkStatus status) {
        return switch (status) {
            case LINKED -> "Test result accepted and linked to task";
            case PENDING_TASK -> "Test result accepted; awaiting task association";
            case LATE -> "Test result accepted; measurement is older than the late-arrival window";
            case DUPLICATE -> "Duplicate submission; original acknowledgement returned";
        };
    }
}
