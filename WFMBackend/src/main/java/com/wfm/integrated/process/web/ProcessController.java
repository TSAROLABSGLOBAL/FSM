package com.wfm.integrated.process.web;

import com.wfm.integrated.process.service.AssignmentAuditService;
import com.wfm.integrated.process.service.FaultReplacementFlowService;
import com.wfm.integrated.process.service.FaultyDeviceService;
import com.wfm.integrated.process.service.ProcessService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.AssignmentEventResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.AssignDevicesRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessExecutionResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.ProcessInstanceUpdate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.SuccessResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.FaultyDeviceDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskDeviceDto;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceCreate;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceUpdate;
import com.wfm.integrated.security.TokenPrincipal;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProcessController {

    private static final Logger log = LoggerFactory.getLogger(ProcessController.class);
    private static final String DEFAULT_TENANT = "default";

    private final ProcessService processService;
    private final AssignmentAuditService assignmentAuditService;
    private final FaultReplacementFlowService faultReplacementFlowService;
    private final FaultyDeviceService faultyDeviceService;

    public ProcessController(
            ProcessService processService,
            AssignmentAuditService assignmentAuditService,
            FaultReplacementFlowService faultReplacementFlowService,
            FaultyDeviceService faultyDeviceService) {
        this.processService = processService;
        this.assignmentAuditService = assignmentAuditService;
        this.faultReplacementFlowService = faultReplacementFlowService;
        this.faultyDeviceService = faultyDeviceService;
    }

    @GetMapping("/process/health")
    public Map<String, String> health() {
        return Map.of("status", "healthy", "service", "process_service");
    }

    @PostMapping("/processes/execute")
    public ProcessExecutionResponse executeProcess(
            @RequestBody ProcessExecutionRequest request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        String tenantId = tenant(principal);
        log.info("POST /processes/execute processId={} orderId={}", request.processId(), request.orderId());
        return processService.executeProcess(request, tenantId);
    }

    @PostMapping("/process-instances")
    public ProcessInstanceResponse createProcessInstance(
            @RequestBody ProcessInstanceCreate data, @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.createProcessInstance(data, tenant(principal));
    }

    @GetMapping("/process-instances")
    public List<ProcessInstanceResponse> listProcessInstances(
            @RequestParam(defaultValue = "0") int skip,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(required = false) String status) {
        return processService.getProcessInstances(DEFAULT_TENANT, skip, Math.min(Math.max(limit, 1), 1000), status);
    }

    @GetMapping("/process-instances/{instanceId}")
    public ProcessInstanceResponse getProcessInstance(
            @PathVariable String instanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.getProcessInstance(instanceId, tenant(principal));
    }

    @GetMapping("/orders/{orderId}/process-instances")
    public List<ProcessInstanceResponse> getProcessInstancesByOrder(@PathVariable String orderId) {
        return processService.getProcessInstancesByOrder(orderId, DEFAULT_TENANT);
    }

    @PutMapping("/process-instances/{instanceId}")
    public ProcessInstanceResponse updateProcessInstance(
            @PathVariable String instanceId,
            @RequestBody ProcessInstanceUpdate update,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.updateProcessInstance(instanceId, tenant(principal), update);
    }

    @PostMapping("/process-instances/{instanceId}/cancel")
    public SuccessResponse cancelProcessInstance(
            @PathVariable String instanceId,
            @RequestParam String reason,
            @AuthenticationPrincipal TokenPrincipal principal) {
        processService.cancelProcessInstance(instanceId, tenant(principal), reason);
        return new SuccessResponse("Process instance cancelled successfully");
    }

    @PostMapping("/task-instances")
    public TaskInstanceResponse createTaskInstance(
            @RequestBody TaskInstanceCreate data, @AuthenticationPrincipal TokenPrincipal principal) {
        String tenantId = tenant(principal);
        TaskInstanceResponse task = processService.createTaskInstance(data, tenantId);
        processService.smartAutoAssign(task.id(), tenantId);
        return task;
    }

    @GetMapping("/task-instances")
    public List<TaskInstanceResponse> listTaskInstances(
            @RequestParam(defaultValue = "0") int skip,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(required = false) String status) {
        try {
            return processService.getTasks(DEFAULT_TENANT, skip, Math.min(Math.max(limit, 1), 1000), status);
        } catch (RuntimeException ex) {
            log.error("GET /task-instances failed, returning empty list", ex);
            return List.of();
        }
    }

    @GetMapping("/task-instances/unassigned")
    public List<TaskInstanceResponse> getUnassignedTasks(
            @RequestParam(required = false) List<String> skills,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.getUnassignedTasks(tenant(principal), skills);
    }

    @GetMapping("/task-instances/{instanceId}")
    public TaskInstanceResponse getTaskInstance(
            @PathVariable String instanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.getTaskInstance(instanceId, tenant(principal));
    }

    @GetMapping("/process-instances/{processInstanceId}/task-instances")
    public List<TaskInstanceResponse> getTasksByProcess(@PathVariable String processInstanceId) {
        return processService.getTaskInstancesByProcess(processInstanceId, DEFAULT_TENANT);
    }

    @GetMapping("/technicians/{technicianId}/task-instances")
    public List<TaskInstanceResponse> getTasksByTechnician(@PathVariable String technicianId) {
        return processService.getTaskInstancesByTechnician(technicianId, DEFAULT_TENANT);
    }

    @GetMapping("/me/task-instances")
    public List<TaskInstanceResponse> getMyTaskInstances(@AuthenticationPrincipal TokenPrincipal principal) {
        if (principal == null) {
            return List.of();
        }
        String identity =
                principal.email() != null && !principal.email().isBlank()
                        ? principal.email()
                        : principal.username();
        return processService.getTaskInstancesForIdentity(identity, tenant(principal));
    }

    @PutMapping("/task-instances/{instanceId}")
    public TaskInstanceResponse updateTaskInstance(
            @PathVariable String instanceId,
            @RequestBody TaskInstanceUpdate update,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.updateTaskInstance(instanceId, tenant(principal), update);
    }

    @GetMapping("/task-instances/{instanceId}/assignment-events")
    public List<AssignmentEventResponse> listAssignmentEvents(
            @PathVariable String instanceId, @AuthenticationPrincipal TokenPrincipal principal) {
        return assignmentAuditService.listForTask(instanceId, tenant(principal));
    }

    @GetMapping("/task-instances/{taskId}/devices")
    public List<TaskDeviceDto> getDevices(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.getDevices(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/devices")
    public TaskInstanceResponse assignDevices(
            @PathVariable String taskId,
            @RequestBody AssignDevicesRequest request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.assignDevices(
                taskId, tenant(principal), request != null ? request.devices() : null);
    }

    @DeleteMapping("/task-instances/{taskId}/devices/{inventoryDeviceId}")
    public TaskInstanceResponse unassignDevice(
            @PathVariable String taskId,
            @PathVariable String inventoryDeviceId,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.unassignDevice(taskId, tenant(principal), inventoryDeviceId);
    }

    @DeleteMapping("/task-instances/{taskId}/devices")
    public TaskInstanceResponse unassignAllDevices(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.unassignAllDevices(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/devices/{inventoryDeviceId}/install")
    public TaskDeviceDto installDevice(
            @PathVariable String taskId,
            @PathVariable String inventoryDeviceId,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.installDevice(taskId, tenant(principal), inventoryDeviceId);
    }

    /** Installed device on the existing work order, and spares in warehouse, store, and van. */
    @GetMapping("/task-instances/{taskId}/fault-replacement")
    public Map<String, Object> inspectFaultReplacement(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.inspect(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/fault-replacement/reserve")
    public Map<String, Object> reserveReplacement(
            @PathVariable String taskId,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.reserve(taskId, tenant(principal), body);
    }

    @PostMapping("/task-instances/{taskId}/fault-replacement/report-fault")
    public Map<String, Object> reportFault(
            @PathVariable String taskId,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.reportFault(taskId, tenant(principal), body);
    }

    @PostMapping("/task-instances/{taskId}/fault-replacement/confirm")
    public Map<String, Object> confirmReplacement(
            @PathVariable String taskId,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.confirm(taskId, tenant(principal), body);
    }

    @PostMapping("/task-instances/{taskId}/fault-replacement/technician-confirm")
    public Map<String, Object> technicianConfirmReplacement(
            @PathVariable String taskId,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.technicianConfirm(taskId, tenant(principal), body);
    }

    @PostMapping("/task-instances/{taskId}/fault-replacement/disposition")
    public Map<String, Object> recordReplacementDisposition(
            @PathVariable String taskId,
            @RequestBody(required = false) Map<String, Object> body,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultReplacementFlowService.disposition(taskId, tenant(principal), body);
    }

    @GetMapping("/task-instances/{taskId}/faulty-devices")
    public List<FaultyDeviceDto> listFaultyDevices(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return faultyDeviceService.list(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/faulty-devices")
    public FaultyDeviceDto markFaultyDevice(
            @PathVariable String taskId,
            @Valid @RequestBody FaultyDeviceDto request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultyDeviceService.mark(taskId, tenant(principal), actor(principal), request);
    }

    @DeleteMapping("/task-instances/{taskId}/faulty-devices/{inventoryDeviceId}")
    public List<FaultyDeviceDto> clearFaultyDevice(
            @PathVariable String taskId,
            @PathVariable String inventoryDeviceId,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return faultyDeviceService.clear(taskId, tenant(principal), inventoryDeviceId, actor(principal));
    }

    @PostMapping("/task-instances/{taskId}/devices/{inventoryDeviceId}/uninstall")
    public TaskDeviceDto uninstallDevice(
            @PathVariable String taskId,
            @PathVariable String inventoryDeviceId,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.uninstallDevice(taskId, tenant(principal), inventoryDeviceId);
    }

    @PostMapping("/task-instances/{taskId}/complete")
    public TaskInstanceResponse completeTask(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> outputData,
            @RequestParam(required = false) String notes,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return processService.completeTask(taskId, tenant(principal), outputData, notes);
    }

    private static String tenant(TokenPrincipal principal) {
        return principal != null && principal.tenantId() != null ? principal.tenantId() : DEFAULT_TENANT;
    }

    private static String actor(TokenPrincipal principal) {
        if (principal == null) {
            return null;
        }
        if (principal.email() != null && !principal.email().isBlank()) {
            return principal.email();
        }
        return principal.username();
    }
}
