package com.wfm.inventorystub.web;

import com.wfm.inventorystub.domain.PlaceEntity;
import com.wfm.inventorystub.dto.AssignDeviceRequest;
import com.wfm.inventorystub.dto.PlaceDto;
import com.wfm.inventorystub.dto.PlaceUpsertRequest;
import com.wfm.inventorystub.dto.ResourceDto;
import com.wfm.inventorystub.service.PlaceService;
import com.wfm.inventorystub.service.ResourceMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * UIM Place (GeographicSite) management: CRUD over places plus assign / unassign of devices to a
 * place. A place carries the coordinates and country a device inherits, powering the
 * "devices near a task / technician location" search.
 */
@RestController
@RequestMapping("${uim.api.base-path}/place")
@Tag(name = "UIM Places", description = "CRUD over places and assign/unassign of devices to a place")
public class PlaceController {

    private final PlaceService placeService;
    private final ResourceMapper mapper;

    public PlaceController(PlaceService placeService, ResourceMapper mapper) {
        this.placeService = placeService;
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "Search places",
            description = "Lists places, optionally filtered by placeType (Warehouse, Store, Vehicle, ...), "
                    + "countryCode (ISO alpha-2) and free-text q (id, name, city, postalCode, address). "
                    + "Total match count is returned in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<PlaceDto>> searchPlaces(
            @RequestParam(required = false) String placeType,
            @RequestParam(required = false) String countryCode,
            @RequestParam(required = false) String q) {
        List<PlaceEntity> matches = placeService.search(placeType, countryCode, q);
        List<PlaceDto> items = matches.stream().map(mapper::toDto).toList();
        return ResponseEntity.ok()
                .header("X-TOTAL-COUNT", String.valueOf(items.size()))
                .body(items);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a place by id",
            description = "Returns a single place by its id (e.g. PLACE-WH-CENTRAL). 404 if unknown.")
    public PlaceDto getPlace(@PathVariable String id) {
        return mapper.toDto(placeService.getById(id));
    }

    @PostMapping
    @Operation(summary = "Create a place",
            description = "Creates a place. Supply a stable id (e.g. PLACE-VAN-123) or omit it to have one "
                    + "generated. Returns 201 with the created place, or 409 if the id already exists.")
    public ResponseEntity<PlaceDto> createPlace(@RequestBody PlaceUpsertRequest request) {
        PlaceEntity created = placeService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toDto(created));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update a place (merge-patch)",
            description = "Applies a partial update — only non-null fields on the body are changed. "
                    + "Use to move a place (latitude/longitude), correct its country/postal code, or "
                    + "deactivate it (status=INACTIVE). 404 if the place is unknown.")
    public PlaceDto updatePlace(@PathVariable String id, @RequestBody PlaceUpsertRequest request) {
        return mapper.toDto(placeService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a place",
            description = "Deletes a place. Returns 204 on success, 404 if unknown, or 409 if devices are "
                    + "still assigned to it (unassign them first).")
    public ResponseEntity<Void> deletePlace(@PathVariable String id) {
        placeService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/devices")
    @Operation(summary = "List devices assigned to a place",
            description = "Returns every resource whose place = {id}. Total count in the X-TOTAL-COUNT header.")
    public ResponseEntity<List<ResourceDto>> devicesAt(@PathVariable String id) {
        List<ResourceDto> items = placeService.devicesAt(id).stream().map(mapper::toDto).toList();
        return ResponseEntity.ok()
                .header("X-TOTAL-COUNT", String.valueOf(items.size()))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .body(items);
    }

    @PostMapping("/{id}/assignDevice")
    @Operation(summary = "Assign a device to a place",
            description = "Places a device at this location (sets resource.place = {id}). Body must include "
                    + "resourceId (aliases: deviceId, id). Returns the updated resource; 404 if the place or "
                    + "device is unknown.")
    public ResourceDto assignDevice(@PathVariable String id, @RequestBody AssignDeviceRequest request) {
        return mapper.toDto(placeService.assignDevice(id, request.resourceId()));
    }

    @PostMapping("/{id}/unassignDevice")
    @Operation(summary = "Unassign a device from a place",
            description = "Removes a device from this location (clears resource.place). Body must include "
                    + "resourceId (aliases: deviceId, id). Returns the updated resource; 404 if the place or "
                    + "device is unknown, or 409 if the device is not currently assigned to this place.")
    public ResourceDto unassignDevice(@PathVariable String id, @RequestBody AssignDeviceRequest request) {
        return mapper.toDto(placeService.unassignDevice(id, request.resourceId()));
    }
}
