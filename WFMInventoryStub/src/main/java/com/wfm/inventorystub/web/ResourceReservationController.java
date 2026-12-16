package com.wfm.inventorystub.web;

import com.wfm.inventorystub.dto.BulkReservationRequest;
import com.wfm.inventorystub.dto.ReservationDeviceRequest;
import com.wfm.inventorystub.dto.ReservationDto;
import com.wfm.inventorystub.dto.ReserveResourceRequest;
import com.wfm.inventorystub.dto.ResourceDto;
import com.wfm.inventorystub.dto.ResourceRef;
import com.wfm.inventorystub.service.ReservationService;
import com.wfm.inventorystub.service.ResourceMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Emulates the Oracle UIM v4 /resourceReservation endpoints used by WFM Backend for
 * assign (reserve), bulk reserve, confirm, install, uninstall, release and delete.
 */
@RestController
@RequestMapping("${uim.api.base-path}/resourceReservation")
@Tag(name = "UIM Resource Reservation", description = "Reserve / confirm / install / release inventory")
public class ResourceReservationController {

    private final ReservationService reservationService;
    private final ResourceMapper mapper;

    public ResourceReservationController(ReservationService reservationService, ResourceMapper mapper) {
        this.reservationService = reservationService;
        this.mapper = mapper;
    }

    /** A2-alt (BULK) — POST /resourceReservation. */
    @PostMapping
    @Operation(summary = "Bulk reserve multiple resources under one reservation number (UIM A2-alt)",
            description = "Creates a reservation covering several resources at once — the field reality where "
                    + "one task needs multiple parts (e.g. ONT device + fiber cable + connectors). Each "
                    + "resource must currently be Available; the call is atomic, so if any resource is not "
                    + "Available it returns 409 and nothing is reserved. On success every resource flips to "
                    + "resourceStatus=Reserved and the reservation is returned with HTTP 201. "
                    + "Reservation number convention: WFM-<tenant>-<orderId>-<taskId>.")
    public ResponseEntity<ReservationDto> reserveBulk(@RequestBody BulkReservationRequest request) {
        ReservationDto dto = mapper.toDto(reservationService.reserveBulk(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    /** §8.2 — unreserve a list of resources (back to Available). Mapped before the dynamic path. */
    @PostMapping("/unreserveResources")
    @Operation(summary = "Clear reservation hold for resources (UIM C2 / release)",
            description = "Releases the reservation hold for a list of resources, identified by "
                    + "[{ \"id\": \"<resourceId>\" }]. Used both to consume on confirmation (UIM C2) and to "
                    + "release on task/process cancellation (§8.2): each resource flips back to "
                    + "resourceStatus=Available and is detached from its reservation (the reservation is marked "
                    + "COMPLETED once empty). Unknown ids are skipped. Returns the list of released ids and a count.")
    public ResponseEntity<Map<String, Object>> unreserveResources(@RequestBody List<ResourceRef> resources) {
        List<String> released = reservationService.unreserve(resources);
        return ResponseEntity.ok(Map.of("released", released, "count", released.size()));
    }

    /** A2 — POST /resourceReservation/{reservationNumber}/reserveResource. */
    @PostMapping("/{reservationNumber}/reserveResource")
    @Operation(summary = "Reserve a single resource under a reservation number (UIM A2)",
            description = "Reserves one resource under the given reservation number, creating the reservation "
                    + "if it does not yet exist or appending to it if it does. The resource must be Available, "
                    + "otherwise 409 is returned. On success the resource flips to resourceStatus=Reserved and "
                    + "the reservation is returned with HTTP 201.")
    public ResponseEntity<ReservationDto> reserveResource(@PathVariable String reservationNumber,
                                                          @RequestBody ReserveResourceRequest request) {
        ReservationDto dto = mapper.toDto(reservationService.reserveSingle(reservationNumber, request));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    /** Install — POST /resourceReservation/{reservationNumber}/installResource. */
    @PostMapping("/{reservationNumber}/installResource")
    @Operation(summary = "Install a reserved device (Reserved → Installed)",
            description = "Transitions a device held by the given reservation from resourceStatus=Reserved to "
                    + "Installed (also sets lifecycleState=INSTALLED, lifecycleSubState=ASSIGNED). Body must "
                    + "include resourceId (aliases: deviceId, id). Returns 404 if the reservation or device is "
                    + "unknown, or 409 if the device is not held by this reservation or is not currently Reserved. "
                    + "The device stays on the reservation so uninstall can roll it back.")
    public ResourceDto installResource(@PathVariable String reservationNumber,
                                       @RequestBody ReservationDeviceRequest request) {
        return mapper.toDto(reservationService.install(reservationNumber, request));
    }

    /** Uninstall — POST /resourceReservation/{reservationNumber}/uninstallResource. */
    @PostMapping("/{reservationNumber}/uninstallResource")
    @Operation(summary = "Uninstall a device (Installed → Reserved)",
            description = "Rolls a device held by the given reservation from resourceStatus=Installed back to "
                    + "Reserved (also restores lifecycleState=UNAVAILABLE, lifecycleSubState=UNASSIGNED). Body "
                    + "must include resourceId (aliases: deviceId, id). Returns 404 if the reservation or device "
                    + "is unknown, or 409 if the device is not held by this reservation or is not currently Installed.")
    public ResourceDto uninstallResource(@PathVariable String reservationNumber,
                                         @RequestBody ReservationDeviceRequest request) {
        return mapper.toDto(reservationService.uninstall(reservationNumber, request));
    }

    /** A3 — GET /resourceReservation/{reservationNumber}. */
    @GetMapping("/{reservationNumber}")
    @Operation(summary = "Read back a reservation (UIM A3 confirm)",
            description = "Returns the reservation for the given number, including its reserved resource ids, "
                    + "reservedFor/reservedForType linkage and state. Used after reserve to confirm the hold "
                    + "(UIM A3). Returns 404 if the reservation number is unknown.")
    public ReservationDto getReservation(@PathVariable String reservationNumber) {
        return mapper.toDto(reservationService.getReservation(reservationNumber));
    }

    /** §8.1 — GET /resourceReservation/resource/id/{resourceId}. */
    @GetMapping("/resource/id/{resourceId}")
    @Operation(summary = "Find the reservation holding a given resource (UIM §8.1)",
            description = "Reverse lookup: given a resource id, returns the reservation that currently holds it. "
                    + "Used by WFM Backend to read a device's reservation status when listing devices assigned "
                    + "to a task. Returns 404 if the resource is not held by any reservation.")
    public ReservationDto getReservationByResource(@PathVariable String resourceId) {
        return mapper.toDto(reservationService.getReservationByResource(resourceId));
    }

    /** §8.2 — DELETE /resourceReservation/{reservationNumber}. */
    @DeleteMapping("/{reservationNumber}")
    @Operation(summary = "Delete a whole reservation and free its resources (UIM release)",
            description = "Deletes the entire reservation and frees every resource it holds (each flips back to "
                    + "resourceStatus=Available). Used when an order/task is cancelled and the whole reservation "
                    + "should be torn down. Returns 204 on success, or 404 if the reservation number is unknown.")
    public ResponseEntity<Void> deleteReservation(@PathVariable String reservationNumber) {
        reservationService.deleteReservation(reservationNumber);
        return ResponseEntity.noContent().build();
    }
}
