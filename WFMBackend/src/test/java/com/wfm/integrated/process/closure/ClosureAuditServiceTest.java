package com.wfm.integrated.process.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.process.domain.ClosureAuditEventDocument;
import com.wfm.integrated.process.repository.ClosureAuditEventRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClosureAuditServiceTest {

    @Mock
    private ClosureAuditEventRepository repository;

    @Test
    void allowedValidation_recordsSingleEvent() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ClosureAuditService service = new ClosureAuditService(repository);

        service.recordValidation(
                "default", "wo-1", "t-1", ClosureEvaluation.ok(), Map.of("scope", "task_complete"));

        ArgumentCaptor<ClosureAuditEventDocument> captor =
                ArgumentCaptor.forClass(ClosureAuditEventDocument.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getEventType())
                .isEqualTo(ClosureAuditEventDocument.EVENT_VALIDATION);
        assertThat(captor.getValue().isAllowed()).isTrue();
    }

    @Test
    void blockedValidation_recordsValidationAndBlockedEvents() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ClosureAuditService service = new ClosureAuditService(repository);
        ClosureEvaluation blocked =
                ClosureEvaluation.blocked(
                        List.of(ClosureReasonCode.EXTERNAL_RESULT_MISSING),
                        "External test result missing for OTDR (otdr)");

        service.recordValidation("default", "wo-1", "t-1", blocked, Map.of());

        ArgumentCaptor<ClosureAuditEventDocument> captor =
                ArgumentCaptor.forClass(ClosureAuditEventDocument.class);
        verify(repository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(ClosureAuditEventDocument::getEventType)
                .containsExactly(
                        ClosureAuditEventDocument.EVENT_VALIDATION,
                        ClosureAuditEventDocument.EVENT_BLOCKED);
        assertThat(captor.getAllValues().get(1).getReasonCodes())
                .contains("EXTERNAL_RESULT_MISSING");
    }

    @Test
    void repositoryFailure_doesNotThrow() {
        when(repository.save(any())).thenThrow(new RuntimeException("db down"));
        ClosureAuditService service = new ClosureAuditService(repository);
        service.recordValidation("default", "wo-1", "t-1", ClosureEvaluation.ok(), Map.of());
    }
}
