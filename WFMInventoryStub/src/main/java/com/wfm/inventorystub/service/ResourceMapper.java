package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.FaultEvidenceRefs;
import com.wfm.inventorystub.domain.FaultStatus;
import com.wfm.inventorystub.domain.PlaceEntity;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import com.wfm.inventorystub.domain.ResourceReservationEntity;
import com.wfm.inventorystub.dto.DispositionDto;
import com.wfm.inventorystub.dto.FaultDto;
import com.wfm.inventorystub.dto.FaultEventDto;
import com.wfm.inventorystub.dto.FaultHistoryDto;
import com.wfm.inventorystub.dto.PlaceDto;
import com.wfm.inventorystub.dto.ReplacementDto;
import com.wfm.inventorystub.dto.ReservationDto;
import com.wfm.inventorystub.dto.ResourceCharacteristicDto;
import com.wfm.inventorystub.dto.ResourceDto;
import com.wfm.inventorystub.dto.ResourceRef;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Converts persistence entities into UIM-shaped JSON DTOs. */
@Component
public class ResourceMapper {

    private final String basePath;

    public ResourceMapper(@Value("${uim.api.base-path}") String basePath) {
        this.basePath = basePath;
    }

    public ResourceDto toDto(ResourceEntity e) {
        List<ResourceCharacteristicDto> chars = new ArrayList<>();
        if (e.getStockLocation() != null) {
            chars.add(new ResourceCharacteristicDto("stockLocation", e.getStockLocation()));
        }
        if (e.getAvailableQuantity() != null) {
            chars.add(new ResourceCharacteristicDto("availableQuantity",
                    String.valueOf(e.getAvailableQuantity())));
        }
        if (e.getCharacteristics() != null) {
            e.getCharacteristics().forEach((k, v) -> chars.add(new ResourceCharacteristicDto(k, v)));
        }
        return new ResourceDto(
                e.getId(),
                e.getType(),
                e.getName(),
                e.getPartNumber(),
                e.getSerialNumber(),
                e.getManufacturer(),
                e.getModelNumber(),
                e.getOperator(),
                e.getCategory(),
                e.getEquipmentType(),
                e.getIpAddress(),
                e.getMacId(),
                e.getAssetTag(),
                e.getResourceStatus(),
                e.getLifecycleState(),
                e.getLifecycleSubState(),
                e.getNetworkLocation(),
                e.getCustomerId(),
                e.getServiceId(),
                e.getPlace(),
                e.getReservationNumber(),
                toFaultDto(e),
                toReplacementDto(e),
                toDispositionDto(e),
                chars.isEmpty() ? null : chars,
                e.getResourceVersion(),
                basePath + "/resource/" + e.getId());
    }

    /** Null when the resource has never had a fault, so healthy stock keeps its original shape. */
    public FaultDto toFaultDto(ResourceEntity e) {
        boolean everFaulted = e.getFaultStatus() != null || e.getFaultReportedAt() != null
                || (e.getFaultCount() != null && e.getFaultCount() > 0);
        if (!everFaulted) {
            return null;
        }
        List<String> evidence = FaultEvidenceRefs.split(e.getFaultEvidenceRefs());
        return new FaultDto(
                e.getFaultStatus() != null ? e.getFaultStatus() : FaultStatus.NONE,
                e.getFaultCode(),
                e.getFaultSeverity(),
                e.getFaultDescription(),
                e.getFaultTicketId(),
                e.getFaultReportedBy(),
                e.getFaultReportedAt(),
                e.getFaultClearedBy(),
                e.getFaultClearedAt(),
                e.getFaultCount(),
                e.getFaultReason(),
                e.getFaultTaskId(),
                e.getFaultWorkOrderId(),
                e.getFaultReportId(),
                evidence.isEmpty() ? null : evidence);
    }

    /** Null when the resource is not part of a replacement pair. */
    public ReplacementDto toReplacementDto(ResourceEntity e) {
        if (e.getReplacedByResourceId() == null && e.getReplacesResourceId() == null) {
            return null;
        }
        return new ReplacementDto(
                e.getReplacedByResourceId(),
                e.getReplacesResourceId(),
                e.getReplacedAt(),
                e.getReplacementReason(),
                e.getReplacementWorkOrderId(),
                e.getReplacementTaskId());
    }

    /** Null until a disposition has been recorded. */
    public DispositionDto toDispositionDto(ResourceEntity e) {
        String action = e.getDispositionAction() != null ? e.getDispositionAction() : e.getDisposition();
        if (action == null && e.getRmaNumber() == null) {
            return null;
        }
        String disposition = e.getDisposition() != null ? e.getDisposition() : action;
        return new DispositionDto(
                action,
                e.getDispositionStatus(),
                e.getRmaNumber(),
                e.getDispositionVendor(),
                e.getDispositionCarrier(),
                e.getDispositionTrackingNumber(),
                e.getDispositionLocation(),
                e.getDispositionNotes(),
                e.getDispositionBy(),
                e.getDispositionAt(),
                disposition);
    }

    public FaultEventDto toDto(ResourceFaultEventEntity e) {
        List<String> evidence = FaultEvidenceRefs.split(e.getEvidenceRefs());
        return new FaultEventDto(
                e.getId(),
                e.getResourceId(),
                e.getEventType(),
                e.getFaultCode(),
                e.getFaultSeverity(),
                e.getDescription(),
                e.getTicketId(),
                e.getWorkOrderId(),
                e.getTaskId(),
                e.getRelatedResourceId(),
                e.getDispositionAction(),
                e.getRmaNumber(),
                e.getFromLifecycleState(),
                e.getToLifecycleState(),
                e.getNotes(),
                e.getRecordedBy(),
                e.getOccurredAt(),
                e.getSource(),
                e.getFaultReason(),
                e.getFaultReportId(),
                evidence.isEmpty() ? null : evidence);
    }

    public FaultHistoryDto toFaultHistoryDto(ResourceEntity resource, List<ResourceFaultEventEntity> events) {
        List<FaultEventDto> items = events.stream().map(this::toDto).toList();
        return new FaultHistoryDto(
                resource.getId(),
                resource.getSerialNumber(),
                resource.getAssetTag(),
                resource.getLifecycleState(),
                toFaultDto(resource),
                toReplacementDto(resource),
                toDispositionDto(resource),
                items.size(),
                items);
    }

    public PlaceDto toDto(PlaceEntity p) {
        return new PlaceDto(
                p.getId(),
                "GeographicSite",
                p.getName(),
                p.getPlaceType(),
                p.getLatitude(),
                p.getLongitude(),
                p.getCountryCode(),
                p.getPostalCode(),
                p.getAddressLine(),
                p.getCity(),
                p.getStateProvince(),
                p.getParentPlaceId(),
                p.getStatus(),
                p.getPlaceVersion(),
                basePath + "/place/" + p.getId());
    }

    public ReservationDto toDto(ResourceReservationEntity r) {
        List<ResourceRef> refs = r.getResourceIds().stream().map(ResourceRef::new).toList();
        return new ReservationDto(
                r.getReservationNumber(),
                r.getReservationType(),
                r.getStartDate(),
                r.getExpiryDate(),
                r.getReservedForType(),
                r.getReservedFor(),
                r.getReason(),
                r.getState(),
                refs);
    }
}
