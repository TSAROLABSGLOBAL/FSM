package com.wfm.integrated.bpmn;

import com.wfm.integrated.bpmn.dto.BpmnCancelRequest;
import com.wfm.integrated.bpmn.dto.BpmnMessageCorrelateRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartRequest;
import com.wfm.integrated.bpmn.dto.BpmnStartResponse;
import com.wfm.integrated.bpmn.dto.BpmnAdvanceResponse;
import com.wfm.integrated.bpmn.dto.BpmnTaskCompleteRequest;

/** Option A: external wfmProcess (Spiff). Option B: embedded placeholder. */
public interface BpmnEngineClient {

    BpmnStartResponse startProcess(String processId, BpmnStartRequest request);

    BpmnAdvanceResponse completeTask(String bpmnTaskId, BpmnTaskCompleteRequest request);

    /**
     * Deliver a message to a waiting catch event. Implementations must throw when the engine
     * cannot be reached so callers can retry without losing the inbound event.
     */
    BpmnAdvanceResponse correlateMessage(String messageName, BpmnMessageCorrelateRequest request);

    void cancelExecution(String executionId, BpmnCancelRequest request);

    default boolean isEmbedded() {
        return false;
    }
}
