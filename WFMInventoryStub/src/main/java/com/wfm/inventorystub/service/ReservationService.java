package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceReservationEntity;
import com.wfm.inventorystub.dto.BulkReservationRequest;
import com.wfm.inventorystub.dto.ReservationDeviceRequest;
import com.wfm.inventorystub.dto.ReserveResourceRequest;
import com.wfm.inventorystub.dto.ResourceRef;
import com.wfm.inventorystub.repository.ResourceRepository;
import com.wfm.inventorystub.repository.ResourceReservationRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Reserve / unreserve / release / install operations against UIM resource reservations. */
@Service
public class ReservationService {

    private static final String STATUS_AVAILABLE = "Available";
    private static final String STATUS_RESERVED = "Reserved";
    private static final String STATUS_INSTALLED = "Installed";
    private static final String LIFECYCLE_INSTALLED = "INSTALLED";
    private static final String LIFECYCLE_UNAVAILABLE = "UNAVAILABLE";
    private static final String SUBSTATE_ASSIGNED = "ASSIGNED";
    private static final String SUBSTATE_UNASSIGNED = "UNASSIGNED";

    private final ResourceRepository resourceRepository;
    private final ResourceReservationRepository reservationRepository;

    public ReservationService(ResourceRepository resourceRepository,
                              ResourceReservationRepository reservationRepository) {
        this.resourceRepository = resourceRepository;
        this.reservationRepository = reservationRepository;
    }

    /** A2 — reserve a single resource under a reservation number. */
    @Transactional
    public ResourceReservationEntity reserveSingle(String reservationNumber, ReserveResourceRequest req) {
        if (req.resourceId() == null || req.resourceId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resourceId is required");
        }
        ResourceEntity resource = requireResource(req.resourceId());
        requireAvailable(resource);

        ResourceReservationEntity reservation = reservationRepository.findById(reservationNumber)
                .orElseGet(() -> newReservation(reservationNumber, req.reservationType(), req.startDate(),
                        req.expiryDate(), req.reservedForType(), req.reservedFor(), req.reason()));
        if (!reservation.getResourceIds().contains(resource.getId())) {
            reservation.getResourceIds().add(resource.getId());
        }
        reservation.setUpdatedAt(OffsetDateTime.now());
        markReserved(resource, reservationNumber);
        return reservationRepository.save(reservation);
    }

    /** A2-alt — bulk reserve: one reservation number covers many resources. */
    @Transactional
    public ResourceReservationEntity reserveBulk(BulkReservationRequest req) {
        if (req.reservationNumber() == null || req.reservationNumber().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reservationNumber is required");
        }
        if (req.resources() == null || req.resources().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resources must not be empty");
        }
        List<ResourceEntity> resources = new ArrayList<>();
        for (BulkReservationRequest.ReservedResource rr : req.resources()) {
            ResourceEntity resource = requireResource(rr.resourceId());
            requireAvailable(resource);
            resources.add(resource);
        }

        ResourceReservationEntity reservation = reservationRepository.findById(req.reservationNumber())
                .orElseGet(() -> newReservation(req.reservationNumber(), req.reservationType(), req.startDate(),
                        req.expiryDate(), req.reservedForType(), req.reservedFor(), req.reason()));
        for (ResourceEntity resource : resources) {
            if (!reservation.getResourceIds().contains(resource.getId())) {
                reservation.getResourceIds().add(resource.getId());
            }
            markReserved(resource, req.reservationNumber());
        }
        reservation.setUpdatedAt(OffsetDateTime.now());
        return reservationRepository.save(reservation);
    }

    @Transactional(readOnly = true)
    public ResourceReservationEntity getReservation(String reservationNumber) {
        return reservationRepository.findById(reservationNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Reservation not found: " + reservationNumber));
    }

    /** Supporting API §8.1 — find the active reservation that holds a given resource. */
    @Transactional(readOnly = true)
    public ResourceReservationEntity getReservationByResource(String resourceId) {
        return reservationRepository.findByResourceId(resourceId).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No reservation for resource: " + resourceId));
    }

    /** C2 / §8.2 — clear the reservation hold for a list of resources (back to Available). */
    @Transactional
    public List<String> unreserve(List<ResourceRef> refs) {
        if (refs == null || refs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request body must contain resource ids");
        }
        List<String> released = new ArrayList<>();
        for (ResourceRef ref : refs) {
            resourceRepository.findById(ref.id()).ifPresent(resource -> {
                String rn = resource.getReservationNumber();
                markAvailable(resource);
                released.add(resource.getId());
                if (rn != null) {
                    reservationRepository.findById(rn).ifPresent(res -> {
                        res.getResourceIds().remove(resource.getId());
                        if (res.getResourceIds().isEmpty()) {
                            res.setState("COMPLETED");
                        }
                        res.setUpdatedAt(OffsetDateTime.now());
                        reservationRepository.save(res);
                    });
                }
            });
        }
        return released;
    }

    /** §8.2 — delete the whole reservation and free all its resources. */
    @Transactional
    public void deleteReservation(String reservationNumber) {
        ResourceReservationEntity reservation = getReservation(reservationNumber);
        for (String resourceId : reservation.getResourceIds()) {
            resourceRepository.findById(resourceId).ifPresent(this::markAvailable);
        }
        reservationRepository.delete(reservation);
    }

    /**
     * Install — flip a reserved device under the reservation to Installed.
     * Keeps the device attached to the reservation so uninstall can roll it back.
     */
    @Transactional
    public ResourceEntity install(String reservationNumber, ReservationDeviceRequest req) {
        ResourceEntity resource = requireHeldResource(reservationNumber, req);
        requireStatus(resource, STATUS_RESERVED);
        markInstalled(resource);
        touchReservation(reservationNumber);
        return resource;
    }

    /**
     * Uninstall — roll an installed device under the reservation back to Reserved.
     */
    @Transactional
    public ResourceEntity uninstall(String reservationNumber, ReservationDeviceRequest req) {
        ResourceEntity resource = requireHeldResource(reservationNumber, req);
        requireStatus(resource, STATUS_INSTALLED);
        resource.setResourceStatus(STATUS_RESERVED);
        resource.setReservationNumber(reservationNumber);
        resource.setLifecycleState(LIFECYCLE_UNAVAILABLE);
        resource.setLifecycleSubState(SUBSTATE_UNASSIGNED);
        resource.setUpdatedAt(OffsetDateTime.now());
        resourceRepository.save(resource);
        touchReservation(reservationNumber);
        return resource;
    }

    private ResourceEntity requireHeldResource(String reservationNumber, ReservationDeviceRequest req) {
        if (req == null || req.resourceId() == null || req.resourceId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resourceId is required");
        }
        ResourceReservationEntity reservation = getReservation(reservationNumber);
        ResourceEntity resource = requireResource(req.resourceId());
        if (!reservation.getResourceIds().contains(resource.getId())
                || !reservationNumber.equals(resource.getReservationNumber())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + resource.getId() + " is not held by reservation " + reservationNumber);
        }
        return resource;
    }

    private ResourceEntity requireResource(String id) {
        return resourceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Resource not found: " + id));
    }

    private void requireAvailable(ResourceEntity resource) {
        if (!STATUS_AVAILABLE.equalsIgnoreCase(resource.getResourceStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + resource.getId() + " is not Available (current: "
                            + resource.getResourceStatus() + ")");
        }
    }

    private void requireStatus(ResourceEntity resource, String expected) {
        if (!expected.equalsIgnoreCase(resource.getResourceStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + resource.getId() + " is not " + expected + " (current: "
                            + resource.getResourceStatus() + ")");
        }
    }

    private void markReserved(ResourceEntity resource, String reservationNumber) {
        resource.setResourceStatus(STATUS_RESERVED);
        resource.setReservationNumber(reservationNumber);
        resource.setUpdatedAt(OffsetDateTime.now());
        resourceRepository.save(resource);
    }

    private void markInstalled(ResourceEntity resource) {
        resource.setResourceStatus(STATUS_INSTALLED);
        resource.setLifecycleState(LIFECYCLE_INSTALLED);
        resource.setLifecycleSubState(SUBSTATE_ASSIGNED);
        resource.setUpdatedAt(OffsetDateTime.now());
        resourceRepository.save(resource);
    }

    private void markAvailable(ResourceEntity resource) {
        resource.setResourceStatus(STATUS_AVAILABLE);
        resource.setReservationNumber(null);
        resource.setUpdatedAt(OffsetDateTime.now());
        resourceRepository.save(resource);
    }

    private void touchReservation(String reservationNumber) {
        reservationRepository.findById(reservationNumber).ifPresent(res -> {
            res.setUpdatedAt(OffsetDateTime.now());
            reservationRepository.save(res);
        });
    }

    private ResourceReservationEntity newReservation(String reservationNumber, String reservationType,
                                                     String startDate, String expiryDate,
                                                     String reservedForType, String reservedFor, String reason) {
        ResourceReservationEntity reservation = new ResourceReservationEntity();
        reservation.setReservationNumber(reservationNumber);
        reservation.setReservationType(reservationType != null ? reservationType : "Shortterm");
        reservation.setStartDate(startDate);
        reservation.setExpiryDate(expiryDate);
        reservation.setReservedForType(reservedForType);
        reservation.setReservedFor(reservedFor);
        reservation.setReason(reason);
        reservation.setState("RESERVED");
        reservation.setCreatedAt(OffsetDateTime.now());
        reservation.setUpdatedAt(OffsetDateTime.now());
        return reservation;
    }
}
