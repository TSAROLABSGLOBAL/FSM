package com.wfm.integrated.integration.tmf646.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

public final class Tmf646Dtos {

    private Tmf646Dtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimePeriod(String startDateTime, String endDateTime) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimeSlot(
            String id,
            String href,
            RelatedParty relatedParty,
            TimePeriod validFor) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedParty(
            String id,
            String href,
            String name,
            String role,
            @JsonProperty("@referredType") String referredType) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedPlace(
            String id,
            String href,
            String name,
            String role,
            Map<String, Object> geographicLocation,
            @JsonProperty("@referredType") String referredType) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedEntity(
            String id,
            String href,
            String name,
            String role,
            @JsonProperty("@referredType") String referredType) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CalendarEventRef(
            String id,
            String href,
            String name,
            @JsonProperty("@referredType") String referredType) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SearchTimeSlot(
            String id,
            String href,
            String searchDate,
            String searchResult,
            List<TimeSlot> availableTimeSlot,
            List<RelatedEntity> relatedEntity,
            RelatedParty relatedParty,
            RelatedPlace relatedPlace,
            List<TimeSlot> requestedTimeSlot,
            String status) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Appointment(
            String id,
            String href,
            String category,
            String creationDate,
            String description,
            String externalId,
            String lastUpdate,
            CalendarEventRef calendarEvent,
            List<RelatedEntity> relatedEntity,
            List<RelatedParty> relatedParty,
            RelatedPlace relatedPlace,
            String status,
            TimePeriod validFor) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Hub(String id, String callback, String query) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EventSubscription(String id, String callback, String query) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EventNotification(String eventType, String correlationId, Map<String, Object> event) {}
}
