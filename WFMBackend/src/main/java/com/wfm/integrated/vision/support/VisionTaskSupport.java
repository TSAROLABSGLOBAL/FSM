package com.wfm.integrated.vision.support;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.ProcessInstanceRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.vision.service.VisionConfigService;
import org.springframework.stereotype.Component;

@Component
public class VisionTaskSupport {

    private final TaskInstanceRepository taskInstanceRepository;
    private final ProcessInstanceRepository processInstanceRepository;
    private final VisionConfigService visionConfigService;

    public VisionTaskSupport(
            TaskInstanceRepository taskInstanceRepository,
            ProcessInstanceRepository processInstanceRepository,
            VisionConfigService visionConfigService) {
        this.taskInstanceRepository = taskInstanceRepository;
        this.processInstanceRepository = processInstanceRepository;
        this.visionConfigService = visionConfigService;
    }

    public TaskInstanceDocument requireTask(String taskInstanceId, String tenantId) {
        return taskInstanceRepository
                .findById(taskInstanceId)
                .filter(task -> tenantId.equals(task.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found: " + taskInstanceId));
    }

    /**
     * Only seeded tasks carry {@code processDefinitionKey}; tasks created from BPMN at runtime leave
     * it null, so the owning process instance's {@code processId} is used instead.
     */
    public String requireProcessId(TaskInstanceDocument task) {
        String key = task.getProcessDefinitionKey();
        if ((key == null || key.isBlank()) && task.getProcessInstanceId() != null) {
            key = processInstanceRepository
                    .findById(task.getProcessInstanceId())
                    .map(ProcessInstanceDocument::getProcessId)
                    .orElse(null);
        }
        if (key == null || key.isBlank()) {
            throw new BusinessRuleViolationException(
                    "Task " + task.getId() + " has no processDefinitionKey — cannot resolve vision profile");
        }
        return key;
    }

    public void ensureVisionEnabled(String taskDefinitionId) {
        if (!visionConfigService.isVisionEnabledForTask(taskDefinitionId)) {
            throw new BusinessRuleViolationException("Vision is not configured for task: " + taskDefinitionId);
        }
    }
}
