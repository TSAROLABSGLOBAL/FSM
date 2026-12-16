package com.wfm.integrated.bpmn.worker;

import java.util.Map;

/** Executes one BPMN service-task topic against existing WFM domain services. */
public interface BpmnServiceTaskHandler {

    /** Topic id matched against serviceTask implementation / name (e.g. {@code wfm.autoAssign}). */
    String topic();

    Map<String, Object> execute(BpmnServiceTaskContext context);
}
