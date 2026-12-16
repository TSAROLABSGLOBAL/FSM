package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import java.util.Map;

public record BpmnServiceTaskContext(
        ProcessInstanceDocument process,
        TaskInstanceDocument relatedTask,
        String tenantId,
        Map<String, Object> variables,
        Map<String, Object> serviceTask) {}
