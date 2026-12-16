package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.process.domain.TaskFaultyDeviceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskFaultyDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.FaultyDeviceDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FaultyDeviceServiceTest {

    @Mock private TaskInstanceRepository taskRepository;
    @Mock private TaskFaultyDeviceRepository faultyDeviceRepository;
    @Mock private InventoryStubClient inventoryStubClient;

    private FaultyDeviceService service;

    @BeforeEach
    void setUp() {
        service = new FaultyDeviceService(taskRepository, faultyDeviceRepository, inventoryStubClient);
    }

    @Test
    void list_returnsPersistedDevices() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        TaskFaultyDeviceDocument saved = saved("dev-1", "No Power");
        saved.setResourceStatus("Installed");
        when(faultyDeviceRepository.findByTaskInstanceIdOrderByCreatedAtAsc("task-1"))
                .thenReturn(List.of(saved));

        List<FaultyDeviceDto> devices = service.list("task-1", "default");

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).inventoryDeviceId()).isEqualTo("dev-1");
        assertThat(devices.get(0).faultReason()).isEqualTo("No Power");
        assertThat(devices.get(0).resourceStatus()).isEqualTo("Faulty");
        assertThat(devices.get(0).macId()).isEqualTo("00:11:22:33:44:55");
        assertThat(devices.get(0).assetTag()).isEqualTo("AST-1");
    }

    @Test
    void list_missingTask() {
        when(taskRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.list("missing", "default"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void mark_reportsFaultAndPersistsSnapshot() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.empty());
        when(inventoryStubClient.reportFault(eq("dev-1"), any())).thenReturn(updatedResource());
        when(faultyDeviceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        FaultyDeviceDto saved = service.mark("task-1", "default", "tech@example.com", request("No Signal", "flapping"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(inventoryStubClient).reportFault(eq("dev-1"), body.capture());
        assertThat(body.getValue())
                .containsEntry("faultCode", "NO_SIGNAL")
                .containsEntry("faultReason", "No Signal")
                .containsEntry("taskId", "task-1")
                .containsEntry("workOrderId", "WO-1")
                .containsEntry("notes", "flapping")
                .containsEntry("reportedBy", "tech@example.com");

        ArgumentCaptor<TaskFaultyDeviceDocument> doc = ArgumentCaptor.forClass(TaskFaultyDeviceDocument.class);
        verify(faultyDeviceRepository).save(doc.capture());
        assertThat(doc.getValue().getInventoryDeviceId()).isEqualTo("dev-1");
        assertThat(doc.getValue().getFaultReason()).isEqualTo("No Signal");
        assertThat(doc.getValue().getMacId()).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(doc.getValue().getAssetTag()).isEqualTo("AST-UPDATED");
        assertThat(doc.getValue().getNotes()).isEqualTo("flapping");
        assertThat(doc.getValue().getResourceStatus()).isEqualTo("Faulty");
        assertThat(saved.faultReason()).isEqualTo("No Signal");
        assertThat(saved.resourceStatus()).isEqualTo("Faulty");
        assertThat(saved.serialNumber()).isEqualTo("SN-UPDATED");
    }

    @Test
    void mark_otherRequiresNotes() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));

        assertThatThrownBy(() -> service.mark("task-1", "default", "tech", request("Other", "  ")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Notes are required");
        verify(inventoryStubClient, never()).reportFault(any(), any());
    }

    @Test
    void mark_rejectsUnknownReason() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));

        assertThatThrownBy(() -> service.mark("task-1", "default", "tech", request("Water damage", null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Unknown fault reason");
        verify(inventoryStubClient, never()).reportFault(any(), any());
    }

    @Test
    void mark_rejectsDuplicate() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.of(saved("dev-1", "No Power")));

        assertThatThrownBy(() -> service.mark("task-1", "default", "tech", request("No Power", null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("already marked faulty");
        verify(inventoryStubClient, never()).reportFault(any(), any());
    }

    @Test
    void mark_replacesAnExistingOpenFaultThenPersists() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.empty());
        when(inventoryStubClient.reportFault(eq("dev-1"), any()))
                .thenThrow(new DownstreamServiceException(
                        "Inventory stub request failed (409): Resource dev-1 already has an open fault (ONT-LOS)",
                        409))
                .thenReturn(updatedResource());
        when(inventoryStubClient.clearFault(eq("dev-1"), any())).thenReturn(updatedResource());
        when(faultyDeviceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        FaultyDeviceDto saved = service.mark("task-1", "default", "tech@example.com", request("No Power", null));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> clearBody = ArgumentCaptor.forClass(Map.class);
        verify(inventoryStubClient).clearFault(eq("dev-1"), clearBody.capture());
        assertThat(clearBody.getValue())
                .containsEntry("clearedBy", "tech@example.com")
                .doesNotContainKey("lifecycleState");
        verify(inventoryStubClient, times(2)).reportFault(eq("dev-1"), any());
        assertThat(saved.faultReason()).isEqualTo("No Power");
        verify(faultyDeviceRepository).save(any());
    }

    @Test
    void mark_doesNotPersistWhenInventoryRejects() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.empty());
        when(inventoryStubClient.reportFault(eq("dev-1"), any()))
                .thenThrow(new DownstreamServiceException(
                        "Resource dev-1 is in terminal lifecycleState RETIRED and cannot be reported faulty",
                        409));

        assertThatThrownBy(() -> service.mark("task-1", "default", "tech", request("Hardware Failure", null)))
                .isInstanceOf(DownstreamServiceException.class);
        verify(inventoryStubClient, never()).clearFault(any(), any());
        verify(faultyDeviceRepository, never()).save(any());
    }

    @Test
    void clear_callsClearFaultThenDeletesRow() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        TaskFaultyDeviceDocument existing = saved("dev-1", "Configuration Issue");
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.of(existing));
        when(faultyDeviceRepository.findByTaskInstanceIdOrderByCreatedAtAsc("task-1"))
                .thenReturn(List.of());

        assertThat(service.clear("task-1", "default", "dev-1", "tech@example.com")).isEmpty();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(inventoryStubClient).clearFault(eq("dev-1"), body.capture());
        assertThat(body.getValue())
                .containsEntry("clearedBy", "tech@example.com")
                .containsKey("resolutionNotes")
                .doesNotContainKey("lifecycleState");
        verify(faultyDeviceRepository).delete(existing);
    }

    @Test
    void clear_missingMark() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.clear("task-1", "default", "dev-1", "tech"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(inventoryStubClient, never()).clearFault(any(), any());
    }

    @Test
    void clear_dropsRowWhenFaultIsAlreadyCleared() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        TaskFaultyDeviceDocument existing = saved("dev-1", "No Power");
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.of(existing));
        when(faultyDeviceRepository.findByTaskInstanceIdOrderByCreatedAtAsc("task-1"))
                .thenReturn(List.of());
        when(inventoryStubClient.clearFault(eq("dev-1"), any()))
                .thenThrow(new DownstreamServiceException("no open fault", 409));

        assertThat(service.clear("task-1", "default", "dev-1", "tech")).isEmpty();
        verify(faultyDeviceRepository).delete(existing);
    }

    @Test
    void clear_keepsRowWhenInventoryIsUnavailable() {
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task()));
        when(faultyDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId("task-1", "dev-1"))
                .thenReturn(Optional.of(saved("dev-1", "No Power")));
        when(inventoryStubClient.clearFault(eq("dev-1"), any()))
                .thenThrow(new DownstreamServiceException("stub down", 502));

        assertThatThrownBy(() -> service.clear("task-1", "default", "dev-1", "tech"))
                .isInstanceOf(DownstreamServiceException.class);
        verify(faultyDeviceRepository, never()).delete(any());
    }

    private static TaskInstanceDocument task() {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId("task-1");
        task.setTenantId("default");
        task.setOrderId("WO-1");
        return task;
    }

    private static FaultyDeviceDto request(String reason, String notes) {
        return new FaultyDeviceDto(
                "dev-1",
                "ONT-1",
                "PN-1",
                "SN-1",
                "00:11:22:33:44:55",
                "AST-1",
                "DJE-2425G",
                "Nokia",
                "ONT",
                "GPON-ONT",
                "Installed",
                "ASSIGNED",
                "PhysicalDevice",
                reason,
                notes,
                null);
    }

    private static TaskFaultyDeviceDocument saved(String id, String reason) {
        TaskFaultyDeviceDocument doc = new TaskFaultyDeviceDocument();
        doc.setId("row-1");
        doc.setTaskInstanceId("task-1");
        doc.setInventoryDeviceId(id);
        doc.setName("ONT-1");
        doc.setMacId("00:11:22:33:44:55");
        doc.setAssetTag("AST-1");
        doc.setFaultReason(reason);
        return doc;
    }

    private static ResourceDto updatedResource() {
        return new ResourceDto(
                "dev-1",
                "PhysicalDevice",
                "ONT-1",
                "PN-1",
                "SN-UPDATED",
                "Nokia",
                "DJE-2425G",
                null,
                "ONT",
                "GPON-ONT",
                null,
                "AA:BB:CC:DD:EE:FF",
                "AST-UPDATED",
                "Installed",
                "FAULTY",
                "ASSIGNED",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
