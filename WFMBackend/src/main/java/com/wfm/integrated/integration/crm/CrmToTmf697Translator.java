package com.wfm.integrated.integration.crm;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Place;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.RelatedParty;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.Work;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrderItem;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkSpecification;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CrmToTmf697Translator {

    private static final String BROADBAND_INSTALLATION = "BroadbandInstallation";

    public WorkOrder translate(Map<String, Object> crmOrder) {
        String crmOrderId = stringValue(crmOrder.get("crmOrderId"));
        if (crmOrderId == null || crmOrderId.isBlank()) {
            crmOrderId = stringValue(crmOrder.get("id"));
        }
        if (crmOrderId == null || crmOrderId.isBlank()) {
            throw new BusinessRuleViolationException("crmOrderId is required");
        }

        String product = stringValue(crmOrder.get("product"));
        if (product == null || product.isBlank()) {
            product = BROADBAND_INSTALLATION;
        }
        if (!BROADBAND_INSTALLATION.equalsIgnoreCase(product)) {
            throw new BusinessRuleViolationException("Unsupported product type: " + product);
        }

        String customerName = stringValue(crmOrder.get("customerName"));
        String customerId = stringValue(crmOrder.get("customerId"));
        String address = stringValue(crmOrder.get("address"));
        Double lat = doubleValue(crmOrder.get("latitude"));
        Double lng = doubleValue(crmOrder.get("longitude"));

        Map<String, Object> geo = Map.of("latitude", lat != null ? lat : 41.878876, "longitude", lng != null ? lng : -87.635915);

        Work work =
                new Work(
                        "Install ONT and activate fiber broadband service",
                        new WorkSpecification("bb-install-001", BROADBAND_INSTALLATION),
                        List.of(new Place("InstallationPlace", address != null ? address : "233 S Wacker Dr, Chicago", geo)),
                        List.of(new RelatedParty(customerId, customerName, "Customer")));

        WorkOrderItem item = new WorkOrderItem("1", "Broadband installation work item", "add", null, work);

        return new WorkOrder(
                null,
                null,
                "FTTH broadband installation for CRM order " + crmOrderId,
                crmOrderId,
                stringValue(crmOrder.getOrDefault("priority", "2")),
                null,
                stringValue(crmOrder.get("requestedCompletionDate")),
                List.of(item),
                List.of(new RelatedParty(customerId, customerName, "Customer")));
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Double doubleValue(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
