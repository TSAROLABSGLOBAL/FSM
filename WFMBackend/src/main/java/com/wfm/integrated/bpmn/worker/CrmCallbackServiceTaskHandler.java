package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.integration.crm.CrmStatusSyncService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CrmCallbackServiceTaskHandler implements BpmnServiceTaskHandler {

    private final CrmStatusSyncService crmStatusSyncService;

    public CrmCallbackServiceTaskHandler(CrmStatusSyncService crmStatusSyncService) {
        this.crmStatusSyncService = crmStatusSyncService;
    }

    @Override
    public String topic() {
        return "wfm.crm";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        Map<String, Object> out = new LinkedHashMap<>();
        String orderId = context.process().getOrderId();
        if (orderId == null) {
            out.put("crm_callback_skipped", true);
            return out;
        }
        String phase =
                context.relatedTask() != null && context.relatedTask().getOperationalPhase() != null
                        ? context.relatedTask().getOperationalPhase()
                        : "completed";
        crmStatusSyncService.onOperationalMilestone(orderId, phase, null);
        out.put("crm_callback", phase);
        return out;
    }
}
