package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.ProcessService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
public class AutoAssignServiceTaskHandler implements BpmnServiceTaskHandler {

    private static final Set<String> OPEN =
            Set.of("pending", "ready", "assigned", "traveling", "arrived", "in_progress");

    private final ProcessService processService;
    private final TaskInstanceRepository taskRepository;

    public AutoAssignServiceTaskHandler(
            @Lazy ProcessService processService, TaskInstanceRepository taskRepository) {
        this.processService = processService;
        this.taskRepository = taskRepository;
    }

    @Override
    public String topic() {
        return "wfm.autoassign";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        List<TaskInstanceDocument> tasks =
                taskRepository.findByProcessInstanceIdAndTenantId(
                        context.process().getId(), context.tenantId());
        int assigned = 0;
        for (TaskInstanceDocument task : tasks) {
            if (task.getAssignedTechnicianId() != null && !task.getAssignedTechnicianId().isBlank()) {
                continue;
            }
            String status = task.getStatus() != null ? task.getStatus().toLowerCase() : "pending";
            if (!OPEN.contains(status) && !"pending".equals(status)) {
                continue;
            }
            processService.smartAutoAssign(task.getId(), context.tenantId());
            assigned++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("auto_assign_count", assigned);
        out.put("auto_assign", true);
        return out;
    }
}
