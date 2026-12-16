package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.process.domain.AssignmentEventDocument;
import com.wfm.integrated.process.repository.AssignmentEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AssignmentAuditServiceTest {

    @Mock
    private AssignmentEventRepository repository;

    private AssignmentAuditService service;

    @BeforeEach
    void setUp() {
        service = new AssignmentAuditService(repository);
        lenient().when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void manualAssignmentRequiresReason() {
        assertThatThrownBy(
                        () ->
                                service.record(
                                        "default",
                                        "task-1",
                                        null,
                                        "tech-1",
                                        AssignmentAuditService.SOURCE_MANUAL,
                                        "  ",
                                        "dispatcher"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Assignment reason is required");
    }

    @Test
    void autoAssignmentPersistsEvent() {
        service.record(
                "default",
                "task-1",
                null,
                "tech-1",
                AssignmentAuditService.SOURCE_AUTO,
                null,
                "system");

        ArgumentCaptor<AssignmentEventDocument> captor =
                ArgumentCaptor.forClass(AssignmentEventDocument.class);
        verify(repository).save(captor.capture());
        AssignmentEventDocument saved = captor.getValue();
        assertThat(saved.getSource()).isEqualTo("auto");
        assertThat(saved.getReason()).isEqualTo("smart_auto_assign");
        assertThat(saved.getToTechnicianId()).isEqualTo("tech-1");
    }
}
