package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.inventory.MaterialInventoryClient;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialQuantity;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialReservationDto;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialReservationLineDto;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.domain.TaskMaterialDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.repository.TaskMaterialRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.MaterialQuantityDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskMaterialDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskMaterialServiceTest {

    private static final String TASK_ID = "task-1";

    @Mock
    private TaskInstanceRepository taskRepository;

    @Mock
    private TaskMaterialRepository materialRepository;

    @Mock
    private MaterialInventoryClient materialClient;

    private TaskMaterialService service;
    private TaskInstanceDocument task;
    private final List<TaskMaterialDocument> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new TaskMaterialService(taskRepository, materialRepository, materialClient);
        task = new TaskInstanceDocument();
        task.setId(TASK_ID);
        task.setTenantId("default");
        task.setStatus("in_progress");
        lenient().when(taskRepository.findById(TASK_ID)).thenReturn(Optional.of(task));
        lenient().when(materialRepository.findByTaskInstanceIdOrderByMaterialIdAsc(TASK_ID))
                .thenAnswer(inv -> List.copyOf(stored));
        lenient().when(materialRepository.save(any())).thenAnswer(inv -> {
            TaskMaterialDocument doc = inv.getArgument(0);
            stored.removeIf(d -> d.getId().equals(doc.getId()));
            stored.add(doc);
            return doc;
        });
        lenient().doAnswer(inv -> {
            TaskMaterialDocument doc = inv.getArgument(0);
            stored.removeIf(d -> d.getId().equals(doc.getId()));
            return null;
        }).when(materialRepository).delete(any());
    }

    @Test
    void reserve_createsReservationNamedAfterTaskWhenNoneExists() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.empty());
        when(materialClient.reserve(TASK_ID, List.of(new MaterialQuantity("RM-001", 10))))
                .thenReturn(reservation(line("RM-001", 10, 0, 62)));

        List<TaskMaterialDto> result = service.reserve(TASK_ID, "default", List.of(new MaterialQuantityDto("RM-001", 10)));

        assertThat(result).singleElement().satisfies(m -> {
            assertThat(m.materialId()).isEqualTo("RM-001");
            assertThat(m.reservedQuantity()).isEqualTo(10);
            assertThat(m.availableQuantity()).isEqualTo(62);
            assertThat(m.status()).isEqualTo("RESERVED");
            assertThat(m.reservationNumber()).isEqualTo(TASK_ID);
        });
        verify(materialClient, never()).updateReservation(anyString(), any());
    }

    @Test
    void reserve_addsToExistingReservedQuantityThroughUpdateReservation() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 10, 0, 62))));
        when(materialClient.updateReservation(
                        TASK_ID, List.of(new MaterialQuantity("RM-001", 15), new MaterialQuantity("RM-002", 4))))
                .thenReturn(reservation(line("RM-001", 15, 0, 57), line("RM-002", 4, 0, 52)));

        List<TaskMaterialDto> result = service.reserve(TASK_ID, "default",
                List.of(new MaterialQuantityDto("rm-001", 5), new MaterialQuantityDto("RM-002", 4)));

        assertThat(result).extracting(TaskMaterialDto::reservedQuantity).containsExactly(15, 4);
    }

    @Test
    void unreserve_lowersTargetAndDropsLineUnreservedToZero() {
        stored.add(doc("RM-001", 10, 0));
        stored.add(doc("RM-002", 4, 0));
        when(materialClient.getReservation(TASK_ID))
                .thenReturn(Optional.of(reservation(line("RM-001", 10, 0, 62), line("RM-002", 4, 0, 52))));
        when(materialClient.updateReservation(
                        TASK_ID, List.of(new MaterialQuantity("RM-001", 7), new MaterialQuantity("RM-002", 0))))
                .thenReturn(reservation(line("RM-001", 7, 0, 65)));

        List<TaskMaterialDto> result = service.unreserve(TASK_ID, "default",
                List.of(new MaterialQuantityDto("RM-001", 3), new MaterialQuantityDto("RM-002", 4)));

        assertThat(result).singleElement().satisfies(m -> {
            assertThat(m.materialId()).isEqualTo("RM-001");
            assertThat(m.reservedQuantity()).isEqualTo(7);
        });
    }

    @Test
    void unreserve_rejectsMoreThanReserved() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 2, 0, 70))));

        assertThatThrownBy(() -> service.unreserve(TASK_ID, "default", List.of(new MaterialQuantityDto("RM-001", 3))))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("only 2 reserved");
        verify(materialClient, never()).updateReservation(anyString(), any());
    }

    @Test
    void unreserveAll_setsEveryReservedLineToZero() {
        stored.add(doc("RM-001", 10, 0));
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 10, 0, 62))));
        when(materialClient.updateReservation(TASK_ID, List.of(new MaterialQuantity("RM-001", 0))))
                .thenReturn(reservation());

        assertThat(service.unreserveAll(TASK_ID, "default")).isEmpty();
        assertThat(stored).isEmpty();
    }

    @Test
    void confirm_consumesAllReservedQuantity_thenReleaseRollsBack() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 10, 0, 62))));
        when(materialClient.confirm(TASK_ID, List.of(new MaterialQuantity("RM-001", 10))))
                .thenReturn(reservation(line("RM-001", 0, 10, 62)));

        assertThat(service.confirm(TASK_ID, "default")).singleElement().satisfies(m -> {
            assertThat(m.status()).isEqualTo("CONFIRMED");
            assertThat(m.confirmedQuantity()).isEqualTo(10);
            assertThat(m.reservedQuantity()).isZero();
        });

        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 0, 10, 62))));
        when(materialClient.release(TASK_ID, List.of(new MaterialQuantity("RM-001", 10))))
                .thenReturn(reservation(line("RM-001", 10, 0, 62)));

        assertThat(service.release(TASK_ID, "default")).singleElement().satisfies(m -> {
            assertThat(m.status()).isEqualTo("RESERVED");
            assertThat(m.reservedQuantity()).isEqualTo(10);
        });
    }

    @Test
    void release_withNothingConfirmedIsRejected() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.of(reservation(line("RM-001", 10, 0, 62))));

        assertThatThrownBy(() -> service.release(TASK_ID, "default"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void confirm_withoutReservationIsNotFound() {
        when(materialClient.getReservation(TASK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirm(TASK_ID, "default"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void completedTask_rejectsChangesButStillListsMaterials() {
        task.setStatus("completed");
        stored.add(doc("RM-001", 0, 10));

        assertThatThrownBy(() -> service.reserve(TASK_ID, "default", List.of(new MaterialQuantityDto("RM-001", 1))))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.unreserveAll(TASK_ID, "default"))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.confirm(TASK_ID, "default"))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.release(TASK_ID, "default"))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThat(service.list(TASK_ID, "default")).hasSize(1);
        verify(materialClient, never()).getReservation(anyString());
    }

    @Test
    void status_reflectsReservedAndConfirmedSplit() {
        assertThat(TaskMaterialService.status(5, 0)).isEqualTo("RESERVED");
        assertThat(TaskMaterialService.status(0, 5)).isEqualTo("CONFIRMED");
        assertThat(TaskMaterialService.status(2, 3)).isEqualTo("PARTIALLY_CONFIRMED");
    }

    private static MaterialReservationDto reservation(MaterialReservationLineDto... lines) {
        return new MaterialReservationDto(TASK_ID, "RESERVED", List.of(lines));
    }

    private static MaterialReservationLineDto line(String id, int reserved, int consumed, int available) {
        return new MaterialReservationLineDto(id, id + " name", "1 box", "Acme", "spec", reserved, consumed, available);
    }

    private static TaskMaterialDocument doc(String materialId, int reserved, int confirmed) {
        TaskMaterialDocument doc = new TaskMaterialDocument();
        doc.setId("doc-" + materialId);
        doc.setTaskInstanceId(TASK_ID);
        doc.setReservationNumber(TASK_ID);
        doc.setMaterialId(materialId);
        doc.setReservedQuantity(reserved);
        doc.setConfirmedQuantity(confirmed);
        doc.setStatus(TaskMaterialService.status(reserved, confirmed));
        return doc;
    }
}
