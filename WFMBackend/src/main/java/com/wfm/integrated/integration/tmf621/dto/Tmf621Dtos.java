package com.wfm.integrated.integration.tmf621.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

public final class Tmf621Dtos {

    private Tmf621Dtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TroubleTicket(
            String id,
            String href,
            String externalId,
            String name,
            String description,
            String ticketType,
            String severity,
            String priority,
            String status,
            String creationDate,
            String lastUpdate,
            String expectedResolutionDate,
            List<RelatedParty> relatedParty,
            List<RelatedEntity> relatedEntity,
            List<RelatedPlace> relatedPlace,
            List<Note> note) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedParty(String id, String name, String role) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedEntity(String id, String href, String role, String referredType) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RelatedPlace(String role, String name, Map<String, Object> geographicLocation) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Note(String id, String text, String author, String date) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Hub(String id, String callback, String query) {}
}
