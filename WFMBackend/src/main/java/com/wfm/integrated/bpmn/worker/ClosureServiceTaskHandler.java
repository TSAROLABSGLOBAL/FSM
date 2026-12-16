package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.process.closure.ClosurePolicy;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.evidence.EvidencePayload;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ClosureServiceTaskHandler implements BpmnServiceTaskHandler {

    private final ClosurePolicy closurePolicy;

    public ClosureServiceTaskHandler(@Autowired(required = false) ClosurePolicy closurePolicy) {
        this.closurePolicy = closurePolicy;
    }

    @Override
    public String topic() {
        return "wfm.closure";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (closurePolicy == null || !closurePolicy.isEnabled() || context.relatedTask() == null) {
            out.put("closure_skipped", true);
            out.put("closure_ok", true);
            return out;
        }
        TaskInstanceDocument task = context.relatedTask();
        EvidencePayload evidence = EvidencePayload.fromOutputData(task.getOutputData());
        closurePolicy.assertReadyToComplete(
                task,
                task.getTaskType() != null ? task.getTaskType() : task.getName(),
                evidence,
                task.getOutputData() != null ? task.getOutputData() : Map.of());
        out.put("closure_ok", true);
        return out;
    }
}
