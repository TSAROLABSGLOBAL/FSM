package com.wfm.integrated.integration.testresult.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultRepositoryIntegrationTest extends PostgresIntegrationTest {

    private static final String SOURCE = "EXFO-TestCloud";

    @Autowired
    private ExternalTestResultRepository resultRepository;

    @Autowired
    private ExternalTestResultEventRepository eventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String insertOrder() {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                id,
                "OSM-" + id);
        return id;
    }

    private String insertTask(String orderId) {
        String id = IdGenerator.newId();
        jdbcTemplate.update(
                "INSERT INTO task_instances (id, tenant_id, order_id, created_at, updated_at) VALUES (?, 'default', ?, now(), now())",
                id,
                orderId);
        return id;
    }

    private static ExternalTestResultDocument result(String externalResultId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        ExternalTestResultDocument doc = new ExternalTestResultDocument();
        doc.setId(IdGenerator.newId());
        doc.setExternalResultId(externalResultId);
        doc.setSourceSystem(SOURCE);
        doc.setExternalOrderId("OSM-778812");
        doc.setTestType("OTDR");
        doc.setStatus("passed");
        doc.setLinkStatus("pending_task");
        doc.setMeasuredAt(now.minus(10, ChronoUnit.MINUTES));
        doc.setReceivedAt(now);
        doc.setCorrelationId("corr-" + UUID.randomUUID());
        doc.setResultPayload(Map.of(
                "results", List.of(Map.of("name", "spliceLoss", "value", 0.12, "unit", "dB")),
                "device", Map.of("model", "FTB-4-PRO", "serialNumber", "SN-99812")));
        return doc;
    }

    private static ExternalTestResultEventDocument event(ExternalTestResultDocument result, String type, Instant at) {
        ExternalTestResultEventDocument event = new ExternalTestResultEventDocument();
        event.setId(IdGenerator.newId());
        event.setTestResultId(result.getId());
        event.setEventType(type);
        event.setLinkStatus(result.getLinkStatus());
        event.setCorrelationId(result.getCorrelationId());
        event.setCreatedAt(at);
        return event;
    }

    private static String uniqueExternalId() {
        return "OTDR-" + UUID.randomUUID();
    }

    @Test
    void save_persistsAllFieldsIncludingJsonPayloadAndTimestamps() {
        String orderId = insertOrder();
        String taskId = insertTask(orderId);
        ExternalTestResultDocument doc = result(uniqueExternalId());
        doc.setWorkOrderId(orderId);
        doc.setTaskId(taskId);
        doc.setLinkStatus("linked");
        doc.setIdempotencyKey("key-" + UUID.randomUUID());
        resultRepository.saveAndFlush(doc);

        ExternalTestResultDocument loaded = resultRepository.findById(doc.getId()).orElseThrow();
        assertThat(loaded.getExternalResultId()).isEqualTo(doc.getExternalResultId());
        assertThat(loaded.getSourceSystem()).isEqualTo(SOURCE);
        assertThat(loaded.getWorkOrderId()).isEqualTo(orderId);
        assertThat(loaded.getTaskId()).isEqualTo(taskId);
        assertThat(loaded.getExternalOrderId()).isEqualTo("OSM-778812");
        assertThat(loaded.getTestType()).isEqualTo("OTDR");
        assertThat(loaded.getStatus()).isEqualTo("passed");
        assertThat(loaded.getLinkStatus()).isEqualTo("linked");
        assertThat(loaded.getMeasuredAt()).isEqualTo(doc.getMeasuredAt());
        assertThat(loaded.getReceivedAt()).isEqualTo(doc.getReceivedAt());
        assertThat(loaded.getIdempotencyKey()).isEqualTo(doc.getIdempotencyKey());
        assertThat(loaded.getCorrelationId()).isEqualTo(doc.getCorrelationId());
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(loaded.getResultPayload()).containsKeys("results", "device");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT result_payload -> 'device' ->> 'serialNumber' FROM external_test_results WHERE id = ?",
                        String.class,
                        doc.getId()))
                .isEqualTo("SN-99812");
    }

    @Test
    void finders_resolveByNaturalKeyIdempotencyKeyOrderTaskAndLinkStatus() {
        String orderId = insertOrder();
        String taskId = insertTask(orderId);
        ExternalTestResultDocument older = result(uniqueExternalId());
        older.setWorkOrderId(orderId);
        older.setTaskId(taskId);
        older.setMeasuredAt(older.getMeasuredAt().minus(1, ChronoUnit.HOURS));
        ExternalTestResultDocument newer = result(uniqueExternalId());
        newer.setWorkOrderId(orderId);
        newer.setTaskId(taskId);
        newer.setIdempotencyKey("key-" + UUID.randomUUID());
        resultRepository.saveAllAndFlush(List.of(older, newer));

        assertThat(resultRepository.findBySourceSystemAndExternalResultId(SOURCE, older.getExternalResultId()))
                .map(ExternalTestResultDocument::getId)
                .contains(older.getId());
        assertThat(resultRepository.existsBySourceSystemAndExternalResultId(SOURCE, newer.getExternalResultId()))
                .isTrue();
        assertThat(resultRepository.existsBySourceSystemAndExternalResultId("Other-System", newer.getExternalResultId()))
                .isFalse();
        assertThat(resultRepository.findByIdempotencyKey(newer.getIdempotencyKey()))
                .map(ExternalTestResultDocument::getId)
                .contains(newer.getId());
        assertThat(resultRepository.findByWorkOrderIdOrderByMeasuredAtDesc(orderId))
                .extracting(ExternalTestResultDocument::getId)
                .containsExactly(newer.getId(), older.getId());
        assertThat(resultRepository.findByTaskIdOrderByMeasuredAtDesc(taskId))
                .extracting(ExternalTestResultDocument::getId)
                .containsExactly(newer.getId(), older.getId());
        assertThat(resultRepository.findFirstByTaskIdOrderByMeasuredAtDescReceivedAtDesc(taskId))
                .map(ExternalTestResultDocument::getId)
                .contains(newer.getId());
        assertThat(resultRepository.findByLinkStatusOrderByReceivedAtAsc("pending_task"))
                .extracting(ExternalTestResultDocument::getId)
                .contains(older.getId(), newer.getId());
    }

    @Test
    void duplicateSubmission_sameSourceAndExternalResultId_isRejectedAndOriginalIsKept() {
        String externalResultId = uniqueExternalId();
        ExternalTestResultDocument original = result(externalResultId);
        resultRepository.saveAndFlush(original);

        ExternalTestResultDocument duplicate = result(externalResultId);
        duplicate.setStatus("failed");
        assertThatThrownBy(() -> resultRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM external_test_results WHERE source_system = ? AND external_result_id = ?",
                        Long.class,
                        SOURCE,
                        externalResultId))
                .isEqualTo(1L);
        assertThat(resultRepository.findBySourceSystemAndExternalResultId(SOURCE, externalResultId))
                .map(ExternalTestResultDocument::getStatus)
                .contains("passed");
    }

    @Test
    void sameExternalResultId_fromDifferentSourceSystems_areDistinctResults() {
        String externalResultId = uniqueExternalId();
        ExternalTestResultDocument first = result(externalResultId);
        ExternalTestResultDocument second = result(externalResultId);
        second.setSourceSystem("Viavi-StrataSync");

        resultRepository.saveAllAndFlush(List.of(first, second));

        assertThat(resultRepository.existsBySourceSystemAndExternalResultId(SOURCE, externalResultId)).isTrue();
        assertThat(resultRepository.existsBySourceSystemAndExternalResultId("Viavi-StrataSync", externalResultId))
                .isTrue();
    }

    @Test
    void idempotencyKey_isUniqueWhenPresentButMayBeOmitted() {
        String key = "key-" + UUID.randomUUID();
        ExternalTestResultDocument first = result(uniqueExternalId());
        first.setIdempotencyKey(key);
        resultRepository.saveAndFlush(first);

        ExternalTestResultDocument reusedKey = result(uniqueExternalId());
        reusedKey.setIdempotencyKey(key);
        assertThatThrownBy(() -> resultRepository.saveAndFlush(reusedKey))
                .isInstanceOf(DataIntegrityViolationException.class);

        ExternalTestResultDocument noKeyA = result(uniqueExternalId());
        ExternalTestResultDocument noKeyB = result(uniqueExternalId());
        resultRepository.saveAllAndFlush(List.of(noKeyA, noKeyB));
        assertThat(resultRepository.findAllById(List.of(noKeyA.getId(), noKeyB.getId()))).hasSize(2);
    }

    @Test
    void invalidStatus_isRejectedByCheckConstraint() {
        ExternalTestResultDocument doc = result(uniqueExternalId());
        doc.setStatus("unknown");

        assertThatThrownBy(() -> resultRepository.saveAndFlush(doc))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownWorkOrderOrTask_isRejectedByForeignKey() {
        ExternalTestResultDocument badOrder = result(uniqueExternalId());
        badOrder.setWorkOrderId(IdGenerator.newId());
        assertThatThrownBy(() -> resultRepository.saveAndFlush(badOrder))
                .isInstanceOf(DataIntegrityViolationException.class);

        ExternalTestResultDocument badTask = result(uniqueExternalId());
        badTask.setTaskId(IdGenerator.newId());
        assertThatThrownBy(() -> resultRepository.saveAndFlush(badTask))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingOrderOrTask_keepsResultAndClearsReference() {
        String orderId = insertOrder();
        String taskId = insertTask(orderId);
        ExternalTestResultDocument doc = result(uniqueExternalId());
        doc.setWorkOrderId(orderId);
        doc.setTaskId(taskId);
        resultRepository.saveAndFlush(doc);

        jdbcTemplate.update("DELETE FROM task_instances WHERE id = ?", taskId);
        jdbcTemplate.update("DELETE FROM orders WHERE id = ?", orderId);

        ExternalTestResultDocument reloaded = resultRepository.findById(doc.getId()).orElseThrow();
        assertThat(reloaded.getWorkOrderId()).isNull();
        assertThat(reloaded.getTaskId()).isNull();
        assertThat(reloaded.getExternalResultId()).isEqualTo(doc.getExternalResultId());
    }

    @Test
    void duplicateSubmission_isRecordedAsEventAgainstOriginalResult() {
        ExternalTestResultDocument original = resultRepository.saveAndFlush(result(uniqueExternalId()));
        Instant receivedAt = original.getReceivedAt();
        eventRepository.saveAndFlush(event(original, ExternalTestResultEventDocument.EVENT_RECEIVED, receivedAt));

        ExternalTestResultDocument existing = resultRepository
                .findBySourceSystemAndExternalResultId(SOURCE, original.getExternalResultId())
                .orElseThrow();
        ExternalTestResultEventDocument duplicate = event(
                existing, ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED, receivedAt.plusSeconds(30));
        duplicate.setLinkStatus("duplicate");
        duplicate.setCorrelationId("corr-retry-" + UUID.randomUUID());
        duplicate.setIdempotencyKey("retry-key");
        duplicate.setMessage("Duplicate submission; original acknowledgement returned");
        duplicate.setDetails(Map.of("status", "passed"));
        eventRepository.saveAndFlush(duplicate);

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM external_test_results WHERE external_result_id = ?",
                        Long.class,
                        original.getExternalResultId()))
                .isEqualTo(1L);
        List<ExternalTestResultEventDocument> history =
                eventRepository.findByTestResultIdOrderByCreatedAtAsc(original.getId());
        assertThat(history)
                .extracting(ExternalTestResultEventDocument::getEventType)
                .containsExactly(
                        ExternalTestResultEventDocument.EVENT_RECEIVED,
                        ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED);
        assertThat(history.get(1).getDetails()).containsEntry("status", "passed");
        assertThat(eventRepository.countByTestResultIdAndEventType(
                        original.getId(), ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED))
                .isEqualTo(1L);
        assertThat(eventRepository.findByCorrelationIdOrderByCreatedAtAsc(duplicate.getCorrelationId()))
                .extracting(ExternalTestResultEventDocument::getId)
                .containsExactly(duplicate.getId());
    }

    @Test
    void event_forUnknownResult_isRejected_andEventsCascadeWithResult() {
        ExternalTestResultDocument orphanTarget = result(uniqueExternalId());
        assertThatThrownBy(() -> eventRepository.saveAndFlush(
                        event(orphanTarget, ExternalTestResultEventDocument.EVENT_RECEIVED, Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);

        ExternalTestResultDocument saved = resultRepository.saveAndFlush(result(uniqueExternalId()));
        eventRepository.saveAndFlush(event(saved, ExternalTestResultEventDocument.EVENT_RECEIVED, Instant.now()));

        resultRepository.deleteById(saved.getId());

        assertThat(eventRepository.findByTestResultIdOrderByCreatedAtAsc(saved.getId())).isEmpty();
    }
}
