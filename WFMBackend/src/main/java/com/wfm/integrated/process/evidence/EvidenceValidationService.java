package com.wfm.integrated.process.evidence;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class EvidenceValidationService {

    private final EvidenceProperties properties;

    public EvidenceValidationService(EvidenceProperties properties) {
        this.properties = properties;
    }

    public void validateForCompletion(String activityType, EvidencePayload evidence) {
        if (!properties.requiresValidationFor(activityType)) {
            return;
        }
        EvidencePayload payload = evidence != null ? evidence : EvidencePayload.empty();
        List<String> missing = new ArrayList<>();
        if (properties.requirePhotos() && payload.photos().isEmpty()) {
            missing.add("photos");
        }
        if (properties.requireSerials() && payload.installedSerials().isEmpty()) {
            missing.add("installed_serials");
        }
        if (properties.requireMaterials() && payload.materialsUsed().isEmpty()) {
            missing.add("materials_used");
        }
        if (properties.requireTestResults() && payload.testResults().isEmpty()) {
            missing.add("test_results");
        }
        if (properties.requireCustomerAck()
                && (payload.customerAcknowledgement() == null
                        || !payload.customerAcknowledgement().isPresent())) {
            missing.add("customer_acknowledgement");
        }
        if (!missing.isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Task completion evidence is incomplete; missing: " + String.join(", ", missing));
        }
    }
}
