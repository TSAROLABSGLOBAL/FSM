package com.wfm.integrated.vision.inventory;

import com.wfm.integrated.vision.service.VisionConfigService;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class MockAssignedInventoryService implements AssignedInventoryService {

    private final VisionConfigService visionConfigService;

    public MockAssignedInventoryService(VisionConfigService visionConfigService) {
        this.visionConfigService = visionConfigService;
    }

    @Override
    public Map<String, Object> getAssignment(String taskInstanceId) {
        return visionConfigService.getMockAssignment(taskInstanceId, null);
    }

    @Override
    public Map<String, Object> getAssignment(String taskInstanceId, String taskDefinitionId) {
        return visionConfigService.getMockAssignment(taskInstanceId, taskDefinitionId);
    }
}
