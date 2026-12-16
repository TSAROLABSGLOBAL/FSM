package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.service.VisionConfigService;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class VisionGateServiceTaskHandler implements BpmnServiceTaskHandler {

    private final VisionConfigService visionConfigService;
    private final TaskEvaluationService taskEvaluationService;

    public VisionGateServiceTaskHandler(
            VisionConfigService visionConfigService, TaskEvaluationService taskEvaluationService) {
        this.visionConfigService = visionConfigService;
        this.taskEvaluationService = taskEvaluationService;
    }

    @Override
    public String topic() {
        return "wfm.vision";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        Map<String, Object> out = new LinkedHashMap<>();
        TaskInstanceDocument task = context.relatedTask();
        if (task == null || task.getTaskDefinitionId() == null) {
            out.put("vision_skipped", true);
            return out;
        }
        if (!visionConfigService.hasValidationProfile(task.getTaskDefinitionId())) {
            out.put("vision_skipped", true);
            out.put("vision_ok", true);
            return out;
        }
        try {
            TaskEvaluationResponse evaluation =
                    taskEvaluationService.evaluateTask(task.getId(), context.tenantId());
            out.put("vision_ok", evaluation.canComplete());
            out.put("vision_message", evaluation.message());
        } catch (Exception ex) {
            out.put("vision_ok", false);
            out.put("vision_message", ex.getMessage());
        }
        return out;
    }
}
