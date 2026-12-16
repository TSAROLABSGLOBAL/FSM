package com.wfm.inventorystub.material;

import com.wfm.inventorystub.material.MaterialInventoryRepository.LineRow;
import com.wfm.inventorystub.material.MaterialInventoryRepository.MaterialRow;
import com.wfm.inventorystub.material.MaterialInventoryRepository.ReservationLineRow;
import com.wfm.inventorystub.material.MaterialInventoryRequests.MaterialQuantity;
import com.wfm.inventorystub.material.MaterialInventoryRequests.ReservationChangeRequest;
import com.wfm.inventorystub.material.MaterialInventoryRequests.ReservationUpdateRequest;
import com.wfm.inventorystub.material.MaterialInventoryRequests.ReserveRequest;
import com.wfm.inventorystub.material.MaterialInventoryResponses.MaterialResponse;
import com.wfm.inventorystub.material.MaterialInventoryResponses.ReservationLineResponse;
import com.wfm.inventorystub.material.MaterialInventoryResponses.ReservationResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search, reserve, update, unreserve, confirm, and release for Material Inventory.
 * A reserve decreases {@code mi_material.quantity}. Unreserve adds that quantity back.
 * Update sets each listed line's reserved quantity, reserving or unreserving the difference.
 * Confirm moves reserved quantity to consumed. Release moves consumed quantity back to reserved.
 */
@Service
public class MaterialInventoryService {

    private enum Change {
        UNRESERVE, CONFIRM, RELEASE
    }

    private record RequestedLine(String materialId, int quantity) {
    }

    private final MaterialInventoryRepository stock;

    public MaterialInventoryService(MaterialInventoryRepository stock) {
        this.stock = stock;
    }

    public List<MaterialResponse> search(String materialId, String materialName, String city) {
        return stock.search(materialId, materialName, city).stream()
                .map(MaterialInventoryService::toMaterial)
                .toList();
    }

    @Transactional
    public ReservationResponse reserve(ReserveRequest request) {
        List<RequestedLine> lines = resolveLines(request.materials());
        String reservationId = reservationId(request.reservationId());
        if (stock.reservationExists(reservationId)) {
            throw MaterialInventoryException.conflict("RESERVATION_ALREADY_EXISTS",
                    "Reservation already exists: " + reservationId,
                    MaterialInventoryException.details("reservationId", reservationId));
        }
        Map<String, MaterialRow> locked = lockMaterials(lines);
        for (RequestedLine line : lines) {
            MaterialRow material = locked.get(line.materialId());
            if (material.quantity() < line.quantity()) {
                throw insufficient(material.materialId(), line.quantity(), material.quantity());
            }
        }
        stock.insertReservation(reservationId);
        for (RequestedLine line : lines) {
            if (stock.reduceQuantity(line.materialId(), line.quantity()) != 1) {
                throw insufficient(line.materialId(), line.quantity(), locked.get(line.materialId()).quantity());
            }
            stock.insertLine(reservationId, line.materialId(), line.quantity());
        }
        return reservation(reservationId);
    }

    public ReservationResponse get(String reservationId) {
        String id = requiredReservationId(reservationId);
        if (!stock.reservationExists(id)) {
            throw missingReservation(id);
        }
        return reservation(id);
    }

    /**
     * Sets the reserved quantity of each listed material to the requested target. A higher target
     * reserves the difference from available stock, including materials not yet on the
     * reservation. A lower target returns the difference to available stock, and zero unreserves
     * the line. Consumed quantity is not changed; release it before unreserving it. A line left
     * with nothing reserved or consumed is removed. Materials not listed are unchanged.
     */
    @Transactional
    public ReservationResponse update(String reservationId, ReservationUpdateRequest request) {
        String id = requiredReservationId(reservationId);
        if (!stock.lockReservation(id)) {
            throw missingReservation(id);
        }
        List<RequestedLine> lines = resolveLines(request.materials().stream()
                .map(target -> new MaterialQuantity(target.materialId(), target.quantity()))
                .toList());
        Map<String, LineRow> lockedLines = new LinkedHashMap<>();
        Map<String, MaterialRow> lockedMaterials = new LinkedHashMap<>();
        for (RequestedLine line : lines) {
            stock.lockLine(id, line.materialId()).ifPresent(current -> lockedLines.put(line.materialId(), current));
            lockedMaterials.put(line.materialId(),
                    stock.lockMaterial(line.materialId()).orElseThrow(() -> missingMaterial(line.materialId())));
        }
        for (RequestedLine line : lines) {
            LineRow current = lockedLines.get(line.materialId());
            int delta = line.quantity() - (current != null ? current.reservedQuantity() : 0);
            int available = lockedMaterials.get(line.materialId()).quantity();
            if (delta > available) {
                throw insufficient(line.materialId(), delta, available);
            }
        }
        for (RequestedLine line : lines) {
            LineRow current = lockedLines.get(line.materialId());
            if (current == null) {
                if (line.quantity() > 0) {
                    stock.reduceQuantity(line.materialId(), line.quantity());
                    stock.insertLine(id, line.materialId(), line.quantity());
                }
                continue;
            }
            int delta = line.quantity() - current.reservedQuantity();
            if (delta > 0) {
                stock.reduceQuantity(line.materialId(), delta);
            } else if (delta < 0) {
                stock.addQuantity(line.materialId(), -delta);
            }
            if (line.quantity() == 0 && current.consumedQuantity() == 0) {
                stock.deleteLine(id, line.materialId());
            } else {
                stock.setReserved(id, line.materialId(), line.quantity());
            }
        }
        stock.touchReservation(id);
        return reservation(id);
    }

    @Transactional
    public ReservationResponse unreserve(String reservationId, ReservationChangeRequest request) {
        return change(reservationId, request, Change.UNRESERVE);
    }

    @Transactional
    public ReservationResponse confirm(String reservationId, ReservationChangeRequest request) {
        return change(reservationId, request, Change.CONFIRM);
    }

    @Transactional
    public ReservationResponse release(String reservationId, ReservationChangeRequest request) {
        return change(reservationId, request, Change.RELEASE);
    }

    private ReservationResponse change(String reservationId, ReservationChangeRequest request, Change change) {
        String id = requiredReservationId(reservationId);
        if (!stock.lockReservation(id)) {
            throw missingReservation(id);
        }
        List<RequestedLine> lines = resolveLines(request.materials());
        Map<String, LineRow> lockedLines = new LinkedHashMap<>();
        for (RequestedLine line : lines) {
            LineRow current = stock.lockLine(id, line.materialId()).orElseThrow(() ->
                    MaterialInventoryException.conflict("MATERIAL_NOT_ON_RESERVATION",
                            "Material " + line.materialId() + " is not on reservation " + id,
                            MaterialInventoryException.details(
                                    "reservationId", id, "materialId", line.materialId())));
            lockedLines.put(line.materialId(), current);
            stock.lockMaterial(line.materialId()).orElseThrow(() -> missingMaterial(line.materialId()));
        }
        for (RequestedLine line : lines) {
            LineRow current = lockedLines.get(line.materialId());
            switch (change) {
                case UNRESERVE, CONFIRM -> {
                    if (line.quantity() > current.reservedQuantity()) {
                        throw exceeds("QUANTITY_EXCEEDS_RESERVED",
                                "Quantity exceeds the reserved quantity for " + line.materialId(),
                                id, line.materialId(), line.quantity(), current.reservedQuantity());
                    }
                }
                case RELEASE -> {
                    if (line.quantity() > current.consumedQuantity()) {
                        throw exceeds("QUANTITY_EXCEEDS_CONSUMED",
                                "Quantity exceeds the consumed quantity for " + line.materialId(),
                                id, line.materialId(), line.quantity(), current.consumedQuantity());
                    }
                }
            }
        }
        for (RequestedLine line : lines) {
            int updated = switch (change) {
                case UNRESERVE -> stock.unreserve(id, line.materialId(), line.quantity());
                case CONFIRM -> stock.confirm(id, line.materialId(), line.quantity());
                case RELEASE -> stock.release(id, line.materialId(), line.quantity());
            };
            if (updated != 1) {
                throw new IllegalStateException("Reservation line " + id + " / " + line.materialId()
                        + " changed during " + change);
            }
            if (change == Change.UNRESERVE) {
                stock.addQuantity(line.materialId(), line.quantity());
            }
        }
        stock.touchReservation(id);
        return reservation(id);
    }

    private Map<String, MaterialRow> lockMaterials(List<RequestedLine> lines) {
        List<String> ids = lines.stream().map(RequestedLine::materialId).sorted().toList();
        Map<String, MaterialRow> locked = new LinkedHashMap<>();
        for (String materialId : ids) {
            locked.put(materialId, stock.lockMaterial(materialId).orElseThrow(() -> missingMaterial(materialId)));
        }
        return locked;
    }

    private List<RequestedLine> resolveLines(List<MaterialQuantity> materials) {
        List<MaterialQuantity> ordered = new ArrayList<>(materials);
        ordered.sort((left, right) -> left.materialId().trim().compareToIgnoreCase(right.materialId().trim()));
        Map<String, Integer> quantities = new LinkedHashMap<>();
        for (MaterialQuantity requested : ordered) {
            String materialId = stock.findMaterialId(requested.materialId().trim())
                    .orElseThrow(() -> missingMaterial(requested.materialId().trim()));
            if (quantities.containsKey(materialId)) {
                throw MaterialInventoryException.badRequest("DUPLICATE_MATERIAL",
                        "Material " + materialId + " is listed more than once");
            }
            quantities.put(materialId, requested.quantity());
        }
        return quantities.entrySet().stream()
                .map(entry -> new RequestedLine(entry.getKey(), entry.getValue()))
                .toList();
    }

    private ReservationResponse reservation(String reservationId) {
        List<ReservationLineRow> lines = stock.reservationLines(reservationId);
        int reserved = lines.stream().mapToInt(ReservationLineRow::reservedQuantity).sum();
        int consumed = lines.stream().mapToInt(ReservationLineRow::consumedQuantity).sum();
        String status;
        if (reserved > 0 && consumed == 0) {
            status = "RESERVED";
        } else if (reserved == 0 && consumed > 0) {
            status = "CONSUMED";
        } else if (reserved > 0) {
            status = "PARTIALLY_CONSUMED";
        } else {
            status = "UNRESERVED";
        }
        List<ReservationLineResponse> materials = lines.stream()
                .map(line -> new ReservationLineResponse(
                        line.materialId(),
                        line.materialName(),
                        line.packSize(),
                        line.manufacturer(),
                        line.specifications(),
                        line.reservedQuantity(),
                        line.consumedQuantity(),
                        line.availableQuantity()))
                .toList();
        return new ReservationResponse(reservationId, status, materials);
    }

    private String reservationId(String requested) {
        if (requested == null || requested.isBlank()) {
            return newReservationId();
        }
        String id = requested.trim();
        if (id.length() > 64 || !id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
            throw MaterialInventoryException.badRequest("RESERVATION_ID_INVALID",
                    "reservationId must be 1-64 characters of letters, digits, '.', '_' or '-'");
        }
        return id;
    }

    private String requiredReservationId(String reservationId) {
        if (reservationId == null || reservationId.isBlank()) {
            throw MaterialInventoryException.badRequest("RESERVATION_ID_INVALID",
                    "reservationId is required");
        }
        return reservationId(reservationId);
    }

    private String newReservationId() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String id = "RSV-" + UUID.randomUUID().toString().replace("-", "")
                    .substring(0, 12).toUpperCase(Locale.ROOT);
            if (!stock.reservationExists(id)) {
                return id;
            }
        }
        throw new IllegalStateException("Could not allocate a reservation id");
    }

    private static MaterialResponse toMaterial(MaterialRow row) {
        return new MaterialResponse(
                row.materialId(), row.materialName(), row.packSize(), row.quantity(),
                row.manufacturer(), row.specifications(), row.stockLocation());
    }

    private static MaterialInventoryException missingMaterial(String materialId) {
        return MaterialInventoryException.notFound("MATERIAL_NOT_FOUND",
                "Material not found: " + materialId,
                MaterialInventoryException.details("materialId", materialId));
    }

    private static MaterialInventoryException missingReservation(String reservationId) {
        return MaterialInventoryException.notFound("RESERVATION_NOT_FOUND",
                "Reservation not found: " + reservationId,
                MaterialInventoryException.details("reservationId", reservationId));
    }

    private static MaterialInventoryException insufficient(String materialId, int requested, int available) {
        return MaterialInventoryException.conflict("INSUFFICIENT_QUANTITY",
                "Requested quantity exceeds available quantity for " + materialId,
                MaterialInventoryException.details(
                        "materialId", materialId, "requested", requested, "available", available));
    }

    private static MaterialInventoryException exceeds(String code, String message, String reservationId,
                                                      String materialId, int requested, int available) {
        return MaterialInventoryException.conflict(code, message, MaterialInventoryException.details(
                "reservationId", reservationId,
                "materialId", materialId,
                "requested", requested,
                "available", available));
    }
}
