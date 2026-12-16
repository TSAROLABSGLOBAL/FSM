package com.wfm.integrated.bpmn;

import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;

/** Option A: external wfmProcess (Spiff). Option B: embedded placeholder. */
public interface BpmnEngineClient {

    BpmnStartResponse startProcess(String processId, BpmnStartRequest request);

    BpmnAdvanceResponse completeTask(String bpmnTaskId, BpmnTaskCompleteRequest request);

    void cancelExecution(String executionId, BpmnCancelRequest request);

    default boolean isEmbedded() {
        return false;
    }
}
