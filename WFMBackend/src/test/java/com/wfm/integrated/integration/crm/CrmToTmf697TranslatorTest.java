package com.wfm.integrated.integration.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.integration.tmf697.dto.Tmf697Dtos.WorkOrder;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CrmToTmf697TranslatorTest {

    private final CrmToTmf697Translator translator = new CrmToTmf697Translator();

    @Test
    void translate_buildsBroadbandInstallationWorkOrder() {
        Map<String, Object> crmOrder =
                Map.of(
                        "crmOrderId", "CRM-ORD-99",
                        "product", "BroadbandInstallation",
                        "customerName", "Jane Doe",
                        "customerId", "CUST-1",
                        "address", "123 Main St");

        WorkOrder workOrder = translator.translate(crmOrder);

        assertThat(workOrder.externalId()).isEqualTo("CRM-ORD-99");
        assertThat(workOrder.workOrderItem()).hasSize(1);
        assertThat(workOrder.workOrderItem().get(0).work().workSpecification().name())
                .isEqualTo("BroadbandInstallation");
    }

    @Test
    void translate_rejectsUnknownProduct() {
        assertThatThrownBy(
                        () -> translator.translate(Map.of("crmOrderId", "X", "product", "MobilePlan")))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
