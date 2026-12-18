package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.LinkStatus;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestDevice;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestDocument;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestMeasurement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultAcknowledgement;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultResponse;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultSubmissionRequest;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultEventRepository;
import com.wfm.integrated.integration.testresult.repository.ExternalTestResultRepository;
import com.wfm.integrated.order.domain.OrderDocument;
import com.wfm.integrated.order.repository.OrderRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class ExternalTestResultServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");
    private static final Duration LATE_THRESHOLD = Duration.ofHours(72);
    private static final String SOURCE = "EXFO-TestCloud";
    private static final String ORDER_ID = "aaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String TASK_ID = "bbbbbbbbbbbbbbbbbbbbbbbb";

    @Mock
    private ExternalTestResultRepository resultRepository;

    @Mock
    private ExternalTestResultEventRepository eventRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private TaskInstanceRepository taskInstanceRepository;

    private ExternalTestResultService service;

    @BeforeEach
    void setUp() {
        service = new ExternalTestResultService(
                resultRepository,
                eventRepository,
                orderRepository,
                taskInstanceRepository,
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                new ObjectMapper(),
                Clock.fixed(NOW, ZoneOffset.UTC),
                LATE_THRESHOLD,
                List.of("OTDR", "POWER_METER"));
    }

    private static TestResultSubmissionRequest request(
            String externalResultId, String workOrderId, String externalOrderId, String taskId, Instant measuredAt) {
        return new TestResultSubmissionRequest(
                externalResultId,
                SOURCE,
                workOrderId,
                externalOrderId,
                taskId,
                "otdr",
                "passed",
                measuredAt.atOffset(ZoneOffset.UTC),
                List.of(new TestMeasurement("spliceLoss", 0.12, "dB", BigDecimal.ZERO, new BigDecimal("0.3"), "passed")),
                new TestDevice("FTB-4-PRO", "EXFO", "SN-1", "3.2.1", null),
                new TestDocument("trace.sor", "application/octet-stream", null, "AAEC", 3L),
                Map.of("wavelengthNm", 1550));
    }

    private static TestResultSubmissionRequest linkedRequest(String externalResultId) {
        return request(externalResultId, ORDER_ID, null, TASK_ID, NOW.minusSeconds(60));
    }

    private static OrderDocument order() {
        OrderDocument order = new OrderDocument();
        order.setId(ORDER_ID);
        order.setExternalId("OSM-1");
        return order;
    }

    private static TaskInstanceDocument task(String orderId) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(TASK_ID);
        task.setOrderId(orderId);
        return task;
    }

    private static ExternalTestResultDocument stored(String externalResultId) {
        ExternalTestResultDocument doc = new ExternalTestResultDocument();
        doc.setId("cccccccccccccccccccccccc");
        doc.setExternalResultId(externalResultId);
        doc.setSourceSystem(SOURCE);
        doc.setWorkOrderId(ORDER_ID);
        doc.setExternalOrderId("OSM-1");
        doc.setTaskId(TASK_ID);
        doc.setTestType("OTDR");
        doc.setStatus("passed");
        doc.setLinkStatus("linked");
        doc.setMeasuredAt(NOW.minusSeconds(60));
        doc.setReceivedAt(NOW.minusSeconds(30));
        return doc;
    }

    private void givenOrderAndTask() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order()));
        when(taskInstanceRepository.findById(TASK_ID)).thenReturn(Optional.of(task(ORDER_ID)));
    }

    private ExternalTestResultEventDocument savedEvent() {
        ArgumentCaptor<ExternalTestResultEventDocument> captor =
                ArgumentCaptor.forClass(ExternalTestResultEventDocument.class);
        verify(eventRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void submit_newResultWithTask_persistsLinkedResultAndReceivedEvent() {
        givenOrderAndTask();

        TestResultAcknowledgement ack = service.submit(linkedRequest("R-1"), "key-1", "corr-1");

        ArgumentCaptor<ExternalTestResultDocument> captor = ArgumentCaptor.forClass(ExternalTestResultDocument.class);
        verify(resultRepository).saveAndFlush(captor.capture());
        ExternalTestResultDocument saved = captor.getValue();
        assertThat(saved.getId()).hasSize(24);
        assertThat(saved.getWorkOrderId()).isEqualTo(ORDER_ID);
        assertThat(saved.getExternalOrderId()).isEqualTo("OSM-1");
        assertThat(saved.getTaskId()).isEqualTo(TASK_ID);
        assertThat(saved.getTestType()).isEqualTo("OTDR");
        assertThat(saved.getLinkStatus()).isEqualTo("linked");
        assertThat(saved.getReceivedAt()).isEqualTo(NOW);
        assertThat(saved.getIdempotencyKey()).isEqualTo("key-1");
        assertThat(saved.getCorrelationId()).isEqualTo("corr-1");
        assertThat(saved.getResultPayload()).containsKeys("results", "device", "document", "attributes");

        ExternalTestResultEventDocument event = savedEvent();
        assertThat(event.getTestResultId()).isEqualTo(saved.getId());
        assertThat(event.getEventType()).isEqualTo(ExternalTestResultEventDocument.EVENT_RECEIVED);
        assertThat(event.getLinkStatus()).isEqualTo("linked");

        assertThat(ack.resultId()).isEqualTo(saved.getId());
        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.LINKED);
        assertThat(ack.idempotencyKey()).isEqualTo("key-1");
        assertThat(ack.correlationId()).isEqualTo("corr-1");
        assertThat(ack.message()).isEqualTo(ExternalTestResultService.messageFor(LinkStatus.LINKED));
    }

    @Test
    void submit_externalOrderIdWithoutTask_resolvesOrderAndIsPendingTask() {
        when(orderRepository.findById("OSM-1")).thenReturn(Optional.of(order()));

        TestResultAcknowledgement ack =
                service.submit(request("R-2", null, "OSM-1", null, NOW.minusSeconds(60)), null, null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.PENDING_TASK);
        assertThat(ack.workOrderId()).isEqualTo(ORDER_ID);
        assertThat(ack.taskId()).isNull();
        assertThat(ack.idempotencyKey()).isEqualTo(SOURCE + ":R-2");
    }

    @Test
    void submit_measuredBeforeLateWindow_isLate() {
        givenOrderAndTask();
        Instant old = NOW.minus(LATE_THRESHOLD).minusSeconds(1);

        TestResultAcknowledgement ack = service.submit(request("R-3", ORDER_ID, null, TASK_ID, old), null, null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.LATE);
    }

    @Test
    void submit_sameSourceAndExternalId_returnsDuplicateAndRecordsEventOnly() {
        ExternalTestResultDocument original = stored("R-4");
        when(resultRepository.findBySourceSystemAndExternalResultId(SOURCE, "R-4"))
                .thenReturn(Optional.of(original));

        TestResultAcknowledgement ack = service.submit(linkedRequest("R-4"), null, "corr-retry");

        verify(resultRepository, never()).saveAndFlush(any());
        verify(orderRepository, never()).findById(any());
        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.DUPLICATE);
        assertThat(ack.resultId()).isEqualTo(original.getId());
        assertThat(ack.receivedAt()).isEqualTo(original.getReceivedAt());
        assertThat(ack.correlationId()).isEqualTo("corr-retry");
        ExternalTestResultEventDocument event = savedEvent();
        assertThat(event.getEventType()).isEqualTo(ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED);
        assertThat(event.getTestResultId()).isEqualTo(original.getId());
        assertThat(event.getDetails()).containsEntry("matchesOriginal", true);
    }

    @Test
    void submit_duplicateWithSubMicrosecondMeasuredAt_matchesStoredOriginal() {
        ExternalTestResultDocument original = stored("R-4b");
        when(resultRepository.findBySourceSystemAndExternalResultId(SOURCE, "R-4b"))
                .thenReturn(Optional.of(original));
        Instant withNanos = original.getMeasuredAt().plusNanos(400);

        service.submit(request("R-4b", ORDER_ID, null, TASK_ID, withNanos), null, null);

        assertThat(savedEvent().getDetails()).containsEntry("matchesOriginal", true);
    }

    @Test
    void submit_idempotencyKeyOfSameResult_returnsDuplicate() {
        ExternalTestResultDocument original = stored("R-5");
        when(resultRepository.findByIdempotencyKey("key-5")).thenReturn(Optional.of(original));

        TestResultAcknowledgement ack = service.submit(linkedRequest("R-5"), "key-5", null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.DUPLICATE);
        assertThat(ack.idempotencyKey()).isEqualTo("key-5");
    }

    @Test
    void submit_idempotencyKeyUsedForDifferentResult_throwsConflict() {
        when(resultRepository.findByIdempotencyKey("key-6")).thenReturn(Optional.of(stored("R-other")));

        assertThatThrownBy(() -> service.submit(linkedRequest("R-6"), "key-6", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("key-6");
    }

    @Test
    void submit_unknownWorkOrder_throwsReferenceError() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(linkedRequest("R-7"), null, null))
                .isInstanceOfSatisfying(TestResultReferenceException.class, ex -> {
                    assertThat(ex.getReason()).isEqualTo("unknown-work-order");
                    assertThat(ex.getMessage()).contains(ORDER_ID);
                });
        verify(resultRepository, never()).saveAndFlush(any());
    }

    @Test
    void submit_unknownExternalOrderId_throwsReferenceError() {
        when(orderRepository.findById("OSM-404")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(request("R-8", null, "OSM-404", null, NOW), null, null))
                .isInstanceOfSatisfying(TestResultReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo("unknown-work-order"));
    }

    @Test
    void submit_externalOrderIdNotMatchingWorkOrder_throwsReferenceError() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order()));

        assertThatThrownBy(() -> service.submit(request("R-9", ORDER_ID, "OSM-2", null, NOW), null, null))
                .isInstanceOfSatisfying(TestResultReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo("work-order-mismatch"));
    }

    @Test
    void submit_unknownTask_throwsReferenceError() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order()));
        when(taskInstanceRepository.findById(TASK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submit(linkedRequest("R-10"), null, null))
                .isInstanceOfSatisfying(TestResultReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo("unknown-task"));
    }

    @Test
    void submit_taskOfAnotherWorkOrder_throwsReferenceError() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order()));
        when(taskInstanceRepository.findById(TASK_ID)).thenReturn(Optional.of(task("dddddddddddddddddddddddd")));

        assertThatThrownBy(() -> service.submit(linkedRequest("R-11"), null, null))
                .isInstanceOfSatisfying(TestResultReferenceException.class,
                        ex -> assertThat(ex.getReason()).isEqualTo("task-order-mismatch"));
    }

    @Test
    void submit_unsupportedTestTypeFutureMeasurementAndLongKey_reportsAllErrors() {
        TestResultSubmissionRequest base = request("R-12", ORDER_ID, null, null, NOW.plus(Duration.ofHours(1)));
        TestResultSubmissionRequest request = new TestResultSubmissionRequest(
                base.externalResultId(), base.sourceSystem(), base.workOrderId(), null, null, "VOLTAGE",
                base.status(), base.measuredAt(), null, null, null, null);
        String longKey = "k".repeat(ExternalTestResultService.MAX_IDEMPOTENCY_KEY_LENGTH + 1);

        assertThatThrownBy(() -> service.submit(request, longKey, null))
                .isInstanceOfSatisfying(TestResultValidationException.class, ex -> assertThat(ex.getErrors())
                        .containsExactly(
                                "Idempotency-Key: must be at most 255 characters",
                                "measuredAt: must not be in the future",
                                "testType: must be one of: OTDR, POWER_METER"));
    }

    @Test
    void submit_withinClockSkew_isAccepted() {
        givenOrderAndTask();
        Instant slightlyAhead = NOW.plus(Duration.ofMinutes(2));

        assertThat(service.submit(request("R-13", ORDER_ID, null, TASK_ID, slightlyAhead), null, null).linkStatus())
                .isEqualTo(LinkStatus.LINKED);
    }

    @Test
    void submit_concurrentInsertLosesRace_returnsWinnerAsDuplicate() {
        givenOrderAndTask();
        ExternalTestResultDocument winner = stored("R-14");
        when(resultRepository.findBySourceSystemAndExternalResultId(SOURCE, "R-14"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(resultRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq"));

        TestResultAcknowledgement ack = service.submit(linkedRequest("R-14"), null, null);

        assertThat(ack.linkStatus()).isEqualTo(LinkStatus.DUPLICATE);
        assertThat(ack.resultId()).isEqualTo(winner.getId());
        assertThat(savedEvent().getEventType()).isEqualTo(ExternalTestResultEventDocument.EVENT_DUPLICATE_RECEIVED);
    }

    @Test
    void submit_constraintViolationWithoutExistingResult_isRethrown() {
        givenOrderAndTask();
        when(resultRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("other"));

        assertThatThrownBy(() -> service.submit(linkedRequest("R-15"), null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void get_returnsResultWithHistoryAndWithoutDocumentContent() {
        givenOrderAndTask();
        service.submit(linkedRequest("R-16"), null, "corr-16");
        ArgumentCaptor<ExternalTestResultDocument> captor = ArgumentCaptor.forClass(ExternalTestResultDocument.class);
        verify(resultRepository).saveAndFlush(captor.capture());
        ExternalTestResultDocument saved = captor.getValue();
        ExternalTestResultEventDocument received = savedEvent();
        when(resultRepository.findById(saved.getId())).thenReturn(Optional.of(saved));
        when(eventRepository.findByTestResultIdOrderByCreatedAtAsc(saved.getId())).thenReturn(List.of(received));

        TestResultResponse response = service.get(saved.getId());

        assertThat(response.resultId()).isEqualTo(saved.getId());
        assertThat(response.linkStatus()).isEqualTo(LinkStatus.LINKED);
        assertThat(response.results()).singleElement().satisfies(m -> {
            assertThat(m.name()).isEqualTo("spliceLoss");
            assertThat(m.upperLimit()).isEqualByComparingTo("0.3");
        });
        assertThat(response.device().serialNumber()).isEqualTo("SN-1");
        assertThat(response.document().fileName()).isEqualTo("trace.sor");
        assertThat(response.document().contentBase64()).isNull();
        assertThat(response.attributes()).containsEntry("wavelengthNm", 1550);
        assertThat(response.history()).singleElement().satisfies(e -> {
            assertThat(e.eventType()).isEqualTo("received");
            assertThat(e.correlationId()).isEqualTo("corr-16");
        });
    }

    @Test
    void get_unknownResult_throwsNotFound() {
        when(resultRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get("missing"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void listByWorkOrder_resolvesOrderAndReturnsResultsWithoutHistory() {
        when(orderRepository.findById("OSM-1")).thenReturn(Optional.of(order()));
        when(resultRepository.findByWorkOrderIdOrderByMeasuredAtDesc(ORDER_ID)).thenReturn(List.of(stored("R-17")));

        List<TestResultResponse> results = service.listByWorkOrder("OSM-1");

        assertThat(results).singleElement().satisfies(r -> {
            assertThat(r.externalResultId()).isEqualTo("R-17");
            assertThat(r.history()).isNull();
        });
    }

    @Test
    void listByWorkOrder_unknownOrder_throwsNotFound() {
        when(orderRepository.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listByWorkOrder("nope")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listByWorkOrder_blankId_throwsValidation() {
        assertThatThrownBy(() -> service.listByWorkOrder(" ")).isInstanceOf(TestResultValidationException.class);
    }
}
