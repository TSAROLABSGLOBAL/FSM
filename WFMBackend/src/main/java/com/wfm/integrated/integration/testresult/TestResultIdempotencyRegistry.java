package com.wfm.integrated.integration.testresult;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

/**
 * Per-instance, non-durable duplicate detection for test result submissions. Results are keyed by
 * {@code sourceSystem:externalResultId}; an {@code Idempotency-Key} header, when sent, is bound to
 * that natural key and may not be reused for a different result.
 */
@Component
public class TestResultIdempotencyRegistry {

    static final Duration RETENTION = Duration.ofHours(24);
    private static final int PURGE_THRESHOLD = 10_000;

    private record ResultEntry(TestResultAcknowledgement acknowledgement, Instant expiresAt) {}

    private record KeyEntry(String naturalKey, Instant expiresAt) {}

    private final ConcurrentMap<String, ResultEntry> results = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, KeyEntry> idempotencyKeys = new ConcurrentHashMap<>();

    public static String naturalKey(String sourceSystem, String externalResultId) {
        return sourceSystem.trim() + ":" + externalResultId.trim();
    }

    /**
     * Records {@code candidate} unless a live entry already exists for {@code naturalKey}.
     *
     * @return the previously accepted acknowledgement when this submission is a duplicate
     * @throws BusinessRuleViolationException if {@code idempotencyKey} was used for another result
     */
    public Optional<TestResultAcknowledgement> registerOrFindPrevious(
            String naturalKey, String idempotencyKey, TestResultAcknowledgement candidate, Instant now) {
        purgeExpiredIfLarge(now);
        Instant expiresAt = now.plus(RETENTION);
        if (idempotencyKey != null) {
            KeyEntry bound = idempotencyKeys.compute(
                    idempotencyKey,
                    (k, existing) -> isLive(existing, now) ? existing : new KeyEntry(naturalKey, expiresAt));
            if (!bound.naturalKey().equals(naturalKey)) {
                throw new BusinessRuleViolationException(
                        "Idempotency-Key '%s' was already used for a different test result"
                                .formatted(idempotencyKey));
            }
        }
        ResultEntry fresh = new ResultEntry(candidate, expiresAt);
        ResultEntry winner = results.compute(
                naturalKey, (k, existing) -> isLive(existing, now) ? existing : fresh);
        return winner == fresh ? Optional.empty() : Optional.of(winner.acknowledgement());
    }

    private static boolean isLive(ResultEntry entry, Instant now) {
        return entry != null && entry.expiresAt().isAfter(now);
    }

    private static boolean isLive(KeyEntry entry, Instant now) {
        return entry != null && entry.expiresAt().isAfter(now);
    }

    private void purgeExpiredIfLarge(Instant now) {
        if (results.size() > PURGE_THRESHOLD) {
            results.values().removeIf(e -> !isLive(e, now));
        }
        if (idempotencyKeys.size() > PURGE_THRESHOLD) {
            idempotencyKeys.values().removeIf(e -> !isLive(e, now));
        }
    }
}
