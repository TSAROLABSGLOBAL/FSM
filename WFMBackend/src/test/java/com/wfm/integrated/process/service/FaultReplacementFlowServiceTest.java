package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.inventory.dto.ReplacementResultDto;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchResult;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskDeviceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FaultReplacementFlowServiceTest {

    @Mock private TaskInstanceRepository taskRepository;
    @Mock private ProcessInstanceRepository processRepository;
    @Mock private TaskDeviceRepository taskDeviceRepository;
    @Mock private InventoryStubClient inventoryStubClient;
    @Mock private ProcessService processService;

    private FaultReplacementFlowService service;

    @BeforeEach
    void setUp() {
        service =
                new FaultReplacementFlowService(
                        taskRepository,
                        processRepository,
                        taskDeviceRepository,
                        inventoryStubClient,
                        processService,
                        null,
                        null,
                        null);
    }

    @Test
    void inspectReadsTheWorkOrderDeviceAndStockAtEachLocation() {
        TaskInstanceDocument task = task("task-1");
        task.getInputData().put("serialNumber", "SN910001");
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(inventoryStubClient.searchInstalled(any()))
                .thenReturn(new ResourceSearchResult(List.of(device("4-1650910", "ONT-3200", "Installed")), 1));
        when(inventoryStubClient.searchResources(any()))
                .thenReturn(new ResourceSearchResult(List.of(device("4-1650920", "ONT-3200", "Available")), 1));

        Map<String, Object> body = service.inspect("task-1", "default");

        assertThat(body.get("ok")).isEqualTo(true);
        assertThat(body.get("status")).isEqualTo("replacements_available");
        assertThat(body.get("replacements")).asList().hasSize(3);
    }

    @Test
    void inspectReportsInsufficientInventoryWithoutFailingTheTask() {
        TaskInstanceDocument task = task("task-1");
        task.getInputData().put("inventoryDeviceId", "4-1650910");
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(inventoryStubClient.getResource("4-1650910"))
                .thenReturn(device("4-1650910", "ONT-3200", "Installed"));
        when(inventoryStubClient.searchResources(any()))
                .thenReturn(new ResourceSearchResult(List.of(), 0));

        Map<String, Object> body = service.inspect("task-1", "default");

        assertThat(body.get("ok")).isEqualTo(true);
        assertThat(body.get("status")).isEqualTo("insufficient_inventory");
        assertThat(body.get("replacements")).asList().isEmpty();
    }

    @Test
    void searchFailureAtOneLocationDoesNotDropTheOthers() {
        TaskInstanceDocument task = task("task-1");
        task.getInputData().put("inventoryDeviceId", "4-1650910");
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(inventoryStubClient.getResource("4-1650910"))
                .thenReturn(device("4-1650910", "ONT-3200", "Installed"));
        when(inventoryStubClient.searchResources(any()))
                .thenReturn(new ResourceSearchResult(List.of(device("4-1650921", "ONT-3200", "Available")), 1))
                .thenThrow(new DownstreamServiceException("store down", 502))
                .thenReturn(new ResourceSearchResult(List.of(device("4-1650920", "ONT-3200", "Available")), 1));

        Map<String, Object> body = service.inspect("task-1", "default");

        assertThat(body.get("status")).isEqualTo("replacements_available");
        assertThat(body.get("replacements")).asList().hasSize(2);
        assertThat(body.get("searchErrors")).asList().hasSize(1);
    }

    @Test
    void confirmReportsTheFaultThenReplacesAndKeepsAConflict() {
        TaskInstanceDocument task = task("task-1");
        task.setOrderId("WO-1");
        task.getInputData().put("inventoryDeviceId", "4-1650910");
        task.getOutputData().put("fault_replacement", Map.of("reservedResourceId", "4-1650920"));
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByOrderIdAndTenantId("WO-1", "default")).thenReturn(List.of(task));
        ResourceDto installed = device("4-1650910", "ONT-3200", "Installed");
        when(inventoryStubClient.getResource("4-1650910")).thenReturn(installed);
        when(inventoryStubClient.reportFault(eq("4-1650910"), any()))
                .thenThrow(new DownstreamServiceException("already faulty", 409));
        ResourceDto suspended = device("4-1650910", "ONT-3200", "Suspended");
        ResourceDto live = device("4-1650920", "ONT-3200", "Installed");
        when(inventoryStubClient.replaceResource(eq("4-1650910"), any()))
                .thenReturn(new ReplacementResultDto(suspended, live, "swap", "WO-1", "replace_equipment"));
        when(taskDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId(any(), any()))
                .thenReturn(Optional.empty());

        Map<String, Object> body = service.confirm("task-1", "default", Map.of());

        assertThat(body.get("ok")).isEqualTo(true);
        assertThat(body.get("status")).isEqualTo("replaced");
        verify(inventoryStubClient).replaceResource(eq("4-1650910"), any());
    }

    @Test
    void technicianConfirmRecordsBothDevicesAndConsumesTheSpare() {
        TaskInstanceDocument task = task("task-1");
        task.setOrderId("WO-1");
        task.getInputData().put("inventoryDeviceId", "4-1650910");
        task.getOutputData().put("fault_replacement", Map.of("reservedResourceId", "4-1650920"));
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(taskRepository.findByOrderIdAndTenantId("WO-1", "default")).thenReturn(List.of(task));
        when(inventoryStubClient.getResource("4-1650910"))
                .thenReturn(device("4-1650910", "ONT-3200", "Installed"));
        when(inventoryStubClient.reportFault(eq("4-1650910"), any()))
                .thenThrow(new DownstreamServiceException("already faulty", 409));
        when(inventoryStubClient.replaceResource(eq("4-1650910"), any()))
                .thenReturn(new ReplacementResultDto(
                        device("4-1650910", "ONT-3200", "Suspended"),
                        device("4-1650920", "ONT-3200", "Installed"),
                        "swap",
                        "WO-1",
                        "replace_equipment"));
        when(inventoryStubClient.recordDisposition(eq("4-1650910"), any()))
                .thenReturn(device("4-1650910", "ONT-3200", "Suspended"));
        when(taskDeviceRepository.findByTaskInstanceIdAndInventoryDeviceId(any(), any()))
                .thenReturn(Optional.empty());

        Map<String, Object> body = service.technicianConfirm(
                "task-1",
                "default",
                Map.of("oldSerialNumber", "SN910001", "newSerialNumber", "SN920001", "confirmedBy", "tech-001"));

        assertThat(body.get("ok")).isEqualTo(true);
        assertThat(body.get("status")).isEqualTo("technician_confirmed");
        @SuppressWarnings("unchecked")
        Map<String, Object> confirmation = (Map<String, Object>) body.get("confirmation");
        assertThat(confirmation.get("oldSerialNumber")).isEqualTo("SN910001");
        assertThat(confirmation.get("newSerialNumber")).isEqualTo("SN920001");
        assertThat(confirmation.get("confirmedBy")).isEqualTo("tech-001");
        assertThat(confirmation.get("inventoryStatus")).isEqualTo("installed");
        assertThat(task.getOutputData().get("fault_replacement")).isInstanceOf(Map.class);
    }

    @Test
    void inventoryOutageOnReserveDoesNotThrow() {
        TaskInstanceDocument task = task("task-1");
        when(taskRepository.findById("task-1")).thenReturn(Optional.of(task));
        when(inventoryStubClient.getResource("4-1650920"))
                .thenThrow(new DownstreamServiceException("down", 502));

        Map<String, Object> body =
                service.reserve("task-1", "default", Map.of("replacementResourceId", "4-1650920"));

        assertThat(body.get("ok")).isEqualTo(false);
        assertThat(body.get("code")).isEqualTo("inventory_unavailable");
        verify(processService, never()).assignDevices(any(), any(), any());
    }

    private static TaskInstanceDocument task(String id) {
        TaskInstanceDocument task = new TaskInstanceDocument();
        task.setId(id);
        task.setTenantId("default");
        task.setOrderId("WO-1");
        return task;
    }

    private static ResourceDto device(String id, String partNumber, String status) {
        return new ResourceDto(
                id,
                "PhysicalDevice",
                "ONT",
                partNumber,
                "SN-" + id,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                status,
                "INSTALLED",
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
