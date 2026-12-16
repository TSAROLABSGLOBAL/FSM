package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.PlaceEntity;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.dto.PlaceUpsertRequest;
import com.wfm.inventorystub.repository.PlaceRepository;
import com.wfm.inventorystub.repository.ResourceRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** CRUD over UIM places plus assign/unassign of devices to a place. */
@Service
public class PlaceService {

    private final PlaceRepository placeRepository;
    private final ResourceRepository resourceRepository;

    public PlaceService(PlaceRepository placeRepository, ResourceRepository resourceRepository) {
        this.placeRepository = placeRepository;
        this.resourceRepository = resourceRepository;
    }

    @Transactional(readOnly = true)
    public List<PlaceEntity> search(String placeType, String countryCode, String q) {
        String needle = q == null ? null : q.toLowerCase(Locale.ROOT);
        return placeRepository.findAll().stream()
                .filter(p -> placeType == null || placeType.isBlank()
                        || placeType.equalsIgnoreCase(p.getPlaceType()))
                .filter(p -> countryCode == null || countryCode.isBlank()
                        || countryCode.equalsIgnoreCase(p.getCountryCode()))
                .filter(p -> needle == null || needle.isBlank() || matchesFreeText(p, needle))
                .toList();
    }

    @Transactional(readOnly = true)
    public PlaceEntity getById(String id) {
        return placeRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Place not found: " + id));
    }

    @Transactional
    public PlaceEntity create(PlaceUpsertRequest req) {
        String id = req.id() != null && !req.id().isBlank()
                ? req.id().trim()
                : "PLACE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        if (placeRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Place already exists: " + id);
        }
        PlaceEntity p = new PlaceEntity();
        p.setId(id);
        p.setName(req.name());
        p.setPlaceType(req.placeType());
        p.setLatitude(req.latitude());
        p.setLongitude(req.longitude());
        p.setCountryCode(req.countryCode());
        p.setPostalCode(req.postalCode());
        p.setAddressLine(req.addressLine());
        p.setCity(req.city());
        p.setStateProvince(req.stateProvince());
        p.setParentPlaceId(req.parentPlaceId());
        p.setStatus(req.status() != null ? req.status() : "ACTIVE");
        p.setCreatedAt(OffsetDateTime.now());
        p.setUpdatedAt(OffsetDateTime.now());
        return placeRepository.save(p);
    }

    /** Partial update — only non-null fields on the request are applied. */
    @Transactional
    public PlaceEntity update(String id, PlaceUpsertRequest req) {
        PlaceEntity p = getById(id);
        if (req.name() != null) {
            p.setName(req.name());
        }
        if (req.placeType() != null) {
            p.setPlaceType(req.placeType());
        }
        if (req.latitude() != null) {
            p.setLatitude(req.latitude());
        }
        if (req.longitude() != null) {
            p.setLongitude(req.longitude());
        }
        if (req.countryCode() != null) {
            p.setCountryCode(req.countryCode());
        }
        if (req.postalCode() != null) {
            p.setPostalCode(req.postalCode());
        }
        if (req.addressLine() != null) {
            p.setAddressLine(req.addressLine());
        }
        if (req.city() != null) {
            p.setCity(req.city());
        }
        if (req.stateProvince() != null) {
            p.setStateProvince(req.stateProvince());
        }
        if (req.parentPlaceId() != null) {
            p.setParentPlaceId(req.parentPlaceId());
        }
        if (req.status() != null) {
            p.setStatus(req.status());
        }
        p.setUpdatedAt(OffsetDateTime.now());
        return placeRepository.save(p);
    }

    /** Deletes a place. Refuses (409) while devices are still assigned so references stay intact. */
    @Transactional
    public void delete(String id) {
        PlaceEntity p = getById(id);
        long assigned = resourceRepository.countByPlace(id);
        if (assigned > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot delete place " + id + " — " + assigned
                            + " device(s) still assigned. Unassign them first.");
        }
        placeRepository.delete(p);
    }

    @Transactional(readOnly = true)
    public List<ResourceEntity> devicesAt(String placeId) {
        getById(placeId);
        return resourceRepository.findByPlace(placeId);
    }

    /** Assigns a device (resource) to a place — sets resource.place = placeId. */
    @Transactional
    public ResourceEntity assignDevice(String placeId, String resourceId) {
        getById(placeId);
        ResourceEntity resource = requireResource(resourceId);
        resource.setPlace(placeId);
        resource.setUpdatedAt(OffsetDateTime.now());
        return resourceRepository.save(resource);
    }

    /** Removes a device from a place. The device must currently sit at {@code placeId}. */
    @Transactional
    public ResourceEntity unassignDevice(String placeId, String resourceId) {
        getById(placeId);
        ResourceEntity resource = requireResource(resourceId);
        if (!placeId.equals(resource.getPlace())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Device " + resourceId + " is not assigned to place " + placeId);
        }
        resource.setPlace(null);
        resource.setUpdatedAt(OffsetDateTime.now());
        return resourceRepository.save(resource);
    }

    private ResourceEntity requireResource(String resourceId) {
        if (resourceId == null || resourceId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resourceId is required");
        }
        return resourceRepository.findById(resourceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Resource not found: " + resourceId));
    }

    private boolean matchesFreeText(PlaceEntity p, String needle) {
        return contains(p.getId(), needle)
                || contains(p.getName(), needle)
                || contains(p.getCity(), needle)
                || contains(p.getPostalCode(), needle)
                || contains(p.getAddressLine(), needle);
    }

    private boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }
}
