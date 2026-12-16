package com.wfm.integrated.integration.tmf697.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

public final class Tmf697Dtos {

    private Tmf697Dtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkOrder(
            String id,
            String href,
            String description,
            String externalId,
            String priority,
            String state,
            String requestedCompletionDate,
            List<WorkOrderItem> workOrderItem,
            List<RelatedParty> relatedParty) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkOrderItem(
            String id, String description, String action, String state, Work work) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Work(
            String description,
            WorkSpecification workSpecification,
            List<Place> place,
            List<RelatedParty> relatedParty) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkSpecification(String id, String name) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Place(String role, String name, Map<String, Object> geographicLocation) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedParty(String id, String name, String role) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CancelWorkOrder(
            String id, String href, String cancellationReason, String state, WorkOrderRef workOrder) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkOrderRef(String id, String href) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Hub(String id, String callback, String query) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EventNotification(
            String eventType, String correlationId, Map<String, Object> event) {}
}
