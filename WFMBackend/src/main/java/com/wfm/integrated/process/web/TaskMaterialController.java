package com.wfm.integrated.process.web;

import com.wfm.integrated.process.service.TaskMaterialService;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.MaterialQuantitiesRequest;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskMaterialDto;
import com.wfm.integrated.security.TokenPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task Details "Reserve Materials" pane. Every operation calls the inventory stub Material
 * Inventory API with the task id as the reservation number and returns the task's materials.
 */
@RestController
public class TaskMaterialController {

    private static final String DEFAULT_TENANT = "default";

    private final TaskMaterialService taskMaterialService;

    public TaskMaterialController(TaskMaterialService taskMaterialService) {
        this.taskMaterialService = taskMaterialService;
    }

    @GetMapping("/task-instances/{taskId}/materials")
    public List<TaskMaterialDto> listMaterials(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.list(taskId, tenant(principal));
    }

    /** Reserve the given quantities, adding to any quantity already reserved for the task. */
    @PostMapping("/task-instances/{taskId}/materials")
    public List<TaskMaterialDto> reserveMaterials(
            @PathVariable String taskId,
            @Valid @RequestBody MaterialQuantitiesRequest request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.reserve(taskId, tenant(principal), request.materials());
    }

    /** Partially unreserve: each quantity is given back from that material's reserved quantity. */
    @PostMapping("/task-instances/{taskId}/materials/unreserve")
    public List<TaskMaterialDto> unreserveMaterials(
            @PathVariable String taskId,
            @Valid @RequestBody MaterialQuantitiesRequest request,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.unreserve(taskId, tenant(principal), request.materials());
    }

    @DeleteMapping("/task-instances/{taskId}/materials")
    public List<TaskMaterialDto> unreserveAllMaterials(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.unreserveAll(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/materials/confirm")
    public List<TaskMaterialDto> confirmMaterials(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.confirm(taskId, tenant(principal));
    }

    @PostMapping("/task-instances/{taskId}/materials/release")
    public List<TaskMaterialDto> releaseMaterials(
            @PathVariable String taskId, @AuthenticationPrincipal TokenPrincipal principal) {
        return taskMaterialService.release(taskId, tenant(principal));
    }

    private static String tenant(TokenPrincipal principal) {
        return principal != null && principal.tenantId() != null ? principal.tenantId() : DEFAULT_TENANT;
    }
}
