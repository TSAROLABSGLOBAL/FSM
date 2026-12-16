package com.wfm.inventorystub.material;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * JDBC access to {@code mi_material} and {@code mi_reservation*}. Device tables are not used.
 */
@Repository
public class MaterialInventoryRepository {

    public record MaterialRow(
            String materialId,
            String materialName,
            String packSize,
            int quantity,
            String manufacturer,
            String specifications,
            String stockLocation) {
    }

    public record LineRow(int reservedQuantity, int consumedQuantity) {
    }

    public record ReservationLineRow(
            String materialId,
            String materialName,
            String packSize,
            String manufacturer,
            String specifications,
            int reservedQuantity,
            int consumedQuantity,
            int availableQuantity) {
    }

    private static final RowMapper<MaterialRow> MATERIAL = (rs, rowNum) -> new MaterialRow(
            rs.getString("material_id"),
            rs.getString("material_name"),
            rs.getString("pack_size"),
            rs.getInt("quantity"),
            rs.getString("manufacturer"),
            rs.getString("specifications"),
            rs.getString("stock_location"));

    private final JdbcTemplate jdbc;

    public MaterialInventoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A city filter matches materials whose {@code stock_location} is a {@code uim_place} in that city
     * (case-insensitive substring, like the device city search).
     */
    public List<MaterialRow> search(String materialId, String materialName, String city) {
        boolean idFilter = hasText(materialId);
        boolean nameFilter = hasText(materialName);
        boolean cityFilter = hasText(city);
        return jdbc.query("""
                SELECT material_id, material_name, pack_size, quantity, manufacturer, specifications,
                       stock_location
                FROM mi_material
                WHERE quantity > 0
                  AND (? = 0 OR LOWER(material_id) LIKE ? ESCAPE '!')
                  AND (? = 0 OR LOWER(material_name) LIKE ? ESCAPE '!')
                  AND (? = 0 OR stock_location IN (
                        SELECT p.id FROM uim_place p WHERE LOWER(p.city) LIKE ? ESCAPE '!'))
                ORDER BY material_id
                """, MATERIAL,
                idFilter ? 1 : 0, idFilter ? like(materialId) : "%",
                nameFilter ? 1 : 0, nameFilter ? like(materialName) : "%",
                cityFilter ? 1 : 0, cityFilter ? like(city) : "%");
    }

    public Optional<String> findMaterialId(String materialId) {
        List<String> ids = jdbc.query("""
                SELECT material_id FROM mi_material WHERE LOWER(material_id) = LOWER(?)
                """, (rs, rowNum) -> rs.getString("material_id"), materialId);
        if (ids.size() > 1) {
            throw new IllegalStateException("More than one material matches " + materialId);
        }
        return ids.stream().findFirst();
    }

    public Optional<MaterialRow> lockMaterial(String materialId) {
        return jdbc.query("""
                SELECT material_id, material_name, pack_size, quantity, manufacturer, specifications,
                       stock_location
                FROM mi_material
                WHERE material_id = ?
                FOR UPDATE
                """, MATERIAL, materialId).stream().findFirst();
    }

    public boolean reservationExists(String reservationId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM mi_reservation WHERE reservation_id = ?",
                Integer.class, reservationId);
        return count != null && count > 0;
    }

    public boolean lockReservation(String reservationId) {
        List<String> ids = jdbc.query(
                "SELECT reservation_id FROM mi_reservation WHERE reservation_id = ? FOR UPDATE",
                (rs, rowNum) -> rs.getString("reservation_id"), reservationId);
        return !ids.isEmpty();
    }

    public Optional<LineRow> lockLine(String reservationId, String materialId) {
        return jdbc.query("""
                SELECT reserved_quantity, consumed_quantity
                FROM mi_reservation_line
                WHERE reservation_id = ? AND material_id = ?
                FOR UPDATE
                """, (rs, rowNum) -> new LineRow(rs.getInt("reserved_quantity"), rs.getInt("consumed_quantity")),
                reservationId, materialId).stream().findFirst();
    }

    public void insertReservation(String reservationId) {
        jdbc.update("""
                INSERT INTO mi_reservation (reservation_id, created_at, updated_at)
                VALUES (?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, reservationId);
    }

    public void insertLine(String reservationId, String materialId, int reservedQuantity) {
        jdbc.update("""
                INSERT INTO mi_reservation_line (
                    reservation_id, material_id, reserved_quantity, consumed_quantity, created_at, updated_at)
                VALUES (?, ?, ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, reservationId, materialId, reservedQuantity);
    }

    public int reduceQuantity(String materialId, int quantity) {
        return jdbc.update("""
                UPDATE mi_material
                SET quantity = quantity - ?, updated_at = CURRENT_TIMESTAMP
                WHERE material_id = ? AND quantity >= ?
                """, quantity, materialId, quantity);
    }

    public void addQuantity(String materialId, int quantity) {
        jdbc.update("""
                UPDATE mi_material
                SET quantity = quantity + ?, updated_at = CURRENT_TIMESTAMP
                WHERE material_id = ?
                """, quantity, materialId);
    }

    public int unreserve(String reservationId, String materialId, int quantity) {
        return jdbc.update("""
                UPDATE mi_reservation_line
                SET reserved_quantity = reserved_quantity - ?, updated_at = CURRENT_TIMESTAMP
                WHERE reservation_id = ? AND material_id = ? AND reserved_quantity >= ?
                """, quantity, reservationId, materialId, quantity);
    }

    public int confirm(String reservationId, String materialId, int quantity) {
        return jdbc.update("""
                UPDATE mi_reservation_line
                SET reserved_quantity = reserved_quantity - ?,
                    consumed_quantity = consumed_quantity + ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE reservation_id = ? AND material_id = ? AND reserved_quantity >= ?
                """, quantity, quantity, reservationId, materialId, quantity);
    }

    public int release(String reservationId, String materialId, int quantity) {
        return jdbc.update("""
                UPDATE mi_reservation_line
                SET consumed_quantity = consumed_quantity - ?,
                    reserved_quantity = reserved_quantity + ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE reservation_id = ? AND material_id = ? AND consumed_quantity >= ?
                """, quantity, quantity, reservationId, materialId, quantity);
    }

    public int setReserved(String reservationId, String materialId, int quantity) {
        return jdbc.update("""
                UPDATE mi_reservation_line
                SET reserved_quantity = ?, updated_at = CURRENT_TIMESTAMP
                WHERE reservation_id = ? AND material_id = ?
                """, quantity, reservationId, materialId);
    }

    public void deleteLine(String reservationId, String materialId) {
        jdbc.update("""
                DELETE FROM mi_reservation_line WHERE reservation_id = ? AND material_id = ?
                """, reservationId, materialId);
    }

    public void touchReservation(String reservationId) {
        jdbc.update("""
                UPDATE mi_reservation SET updated_at = CURRENT_TIMESTAMP WHERE reservation_id = ?
                """, reservationId);
    }

    public List<ReservationLineRow> reservationLines(String reservationId) {
        return jdbc.query("""
                SELECT l.material_id, m.material_name, m.pack_size, m.manufacturer, m.specifications,
                       l.reserved_quantity, l.consumed_quantity, m.quantity
                FROM mi_reservation_line l
                JOIN mi_material m ON m.material_id = l.material_id
                WHERE l.reservation_id = ?
                ORDER BY l.material_id
                """, (rs, rowNum) -> new ReservationLineRow(
                rs.getString("material_id"),
                rs.getString("material_name"),
                rs.getString("pack_size"),
                rs.getString("manufacturer"),
                rs.getString("specifications"),
                rs.getInt("reserved_quantity"),
                rs.getInt("consumed_quantity"),
                rs.getInt("quantity")), reservationId);
    }

    public void insertMaterialIfAbsent(MaterialCatalog.Material material) {
        jdbc.update("""
                INSERT INTO mi_material (
                    material_id, material_name, pack_size, quantity, manufacturer, specifications,
                    stock_location, created_at, updated_at)
                SELECT ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
                WHERE NOT EXISTS (SELECT 1 FROM mi_material existing WHERE existing.material_id = ?)
                """,
                material.materialId(), material.materialName(), material.packSize(), material.quantity(),
                material.manufacturer(), material.specifications(), material.stockLocation(),
                material.materialId());
    }

    /** Backfills the catalog stock location on rows stored before {@code stock_location} existed. */
    public void fillMissingStockLocation(MaterialCatalog.Material material) {
        jdbc.update("""
                UPDATE mi_material
                SET stock_location = ?, updated_at = CURRENT_TIMESTAMP
                WHERE material_id = ? AND stock_location IS NULL
                """, material.stockLocation(), material.materialId());
    }

    public void restoreSeedQuantities() {
        jdbc.update("DELETE FROM mi_reservation_line");
        jdbc.update("DELETE FROM mi_reservation");
        for (MaterialCatalog.Material material : MaterialCatalog.materials()) {
            insertMaterialIfAbsent(material);
            jdbc.update("""
                    UPDATE mi_material
                    SET quantity = ?, stock_location = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE material_id = ?
                    """, material.quantity(), material.stockLocation(), material.materialId());
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String like(String raw) {
        String escaped = raw.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
