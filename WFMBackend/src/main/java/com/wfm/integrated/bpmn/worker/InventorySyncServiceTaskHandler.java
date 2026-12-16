package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.inventory.AssetInventorySyncService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class InventorySyncServiceTaskHandler implements BpmnServiceTaskHandler {

    private final AssetInventorySyncService inventorySyncService;

    public InventorySyncServiceTaskHandler(
            @Autowired(required = false) AssetInventorySyncService inventorySyncService) {
        this.inventorySyncService = inventorySyncService;
    }

    @Override
    public String topic() {
        return "wfm.inventory";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (inventorySyncService == null
                || !inventorySyncService.isEnabled()
                || context.relatedTask() == null) {
            out.put("inventory_sync_skipped", true);
            return out;
        }
        Map<String, Object> sync =
                inventorySyncService.syncOnTaskComplete(
                        context.relatedTask().getId(), context.tenantId());
        out.put("inventory_sync", sync);
        return out;
    }
}
