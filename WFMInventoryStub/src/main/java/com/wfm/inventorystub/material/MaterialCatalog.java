package com.wfm.inventorystub.material;

import java.util.List;

/**
 * Material catalog seeded into {@code mi_material} on startup when a material id is missing.
 * Quantity is the available stock. Pack size is the unit the quantity counts.
 * Stock location is the {@code uim_place.id} holding the stock (places are seeded by DataSeeder).
 */
public final class MaterialCatalog {

    public record Material(
            String materialId,
            String materialName,
            String packSize,
            int quantity,
            String manufacturer,
            String specifications,
            String stockLocation) {
    }

    private MaterialCatalog() {
    }

    public static List<Material> materials() {
        return MATERIALS;
    }

    private static Material row(String id, String name, String packSize, int quantity,
                                String manufacturer, String specifications, String stockLocation) {
        return new Material(id, name, packSize, quantity, manufacturer, specifications, stockLocation);
    }

    private static final List<Material> MATERIALS = List.of(
            row("RM-001", "Roofing Screw with EPDM Washer", "100 pcs/box", 72,
                    "Hilti", "SS 304, 65 mm length, hex head", "PLACE-WH-CENTRAL"),
            row("RM-011", "Roofing Screw with EPDM Washer", "50 pcs/box", 41,
                    "Hilti", "SS 304, 65 mm length, hex head", "PLACE-RS-EAST"),
            row("RM-012", "Roofing Screw with EPDM Washer", "25 pcs/box", 88,
                    "Hilti", "SS 304, 65 mm length, hex head", "PLACE-WH-NYC"),
            row("RM-013", "Roofing Screw with EPDM Washer", "10 pcs/box", 19,
                    "Hilti", "SS 304, 65 mm length, hex head", "PLACE-WH-LA"),
            row("RM-002", "PU Roofing Sealant", "600 ml/cartridge", 56,
                    "Sika", "Polyurethane, weather-resistant", "PLACE-WH-CENTRAL"),
            row("RM-017", "PU Roofing Sealant", "300 ml/cartridge", 33,
                    "Sika", "Polyurethane, weather-resistant", "PLACE-RS-WEST"),
            row("RM-018", "PU Roofing Sealant", "150 ml/cartridge", 94,
                    "Sika", "Polyurethane, weather-resistant", "PLACE-WH-ATLANTA"),
            row("RM-019", "PU Roofing Sealant", "60 ml/cartridge", 27,
                    "Sika", "Polyurethane, weather-resistant", "PLACE-DEPOT-HOUSTON"),
            row("RM-003", "Silicone Roofing Sealant", "300 ml/cartridge", 61,
                    "Dow", "Neutral cure, UV-resistant", "PLACE-WH-CENTRAL"),
            row("RM-020", "Silicone Roofing Sealant", "150 ml/cartridge", 15,
                    "Dow", "Neutral cure, UV-resistant", "PLACE-RS-EAST"),
            row("RM-021", "Silicone Roofing Sealant", "75 ml/cartridge", 83,
                    "Dow", "Neutral cure, UV-resistant", "PLACE-DEPOT-DENVER"),
            row("RM-022", "Silicone Roofing Sealant", "30 ml/cartridge", 46,
                    "Dow", "Neutral cure, UV-resistant", "PLACE-DEPOT-SEATTLE"),
            row("RM-004", "Bitumen Waterproofing Coating", "20 kg/bucket", 38,
                    "Asian Paints SmartCare", "Brush-applied, waterproof coating", "PLACE-WH-CENTRAL"),
            row("RM-023", "Bitumen Waterproofing Coating", "10 kg/bucket", 77,
                    "Asian Paints SmartCare", "Brush-applied, waterproof coating", "PLACE-RS-WEST"),
            row("RM-024", "Bitumen Waterproofing Coating", "5 kg/bucket", 22,
                    "Asian Paints SmartCare", "Brush-applied, waterproof coating", "PLACE-WH-PHOENIX"),
            row("RM-025", "Bitumen Waterproofing Coating", "2 kg/bucket", 91,
                    "Asian Paints SmartCare", "Brush-applied, waterproof coating", "PLACE-WH-MIAMI"),
            row("RM-005", "Waterproofing Membrane", "10 m × 1 m/roll", 54,
                    "STP Limited", "APP-modified bitumen, 3 mm thickness", "PLACE-WH-CENTRAL"),
            row("RM-026", "Waterproofing Membrane", "5 m × 1 m/roll", 68,
                    "STP Limited", "APP-modified bitumen, 3 mm thickness", "PLACE-RS-EAST"),
            row("RM-027", "Waterproofing Membrane", "2.5 m × 1 m/roll", 31,
                    "STP Limited", "APP-modified bitumen, 3 mm thickness", "PLACE-WH-NYC"),
            row("RM-028", "Waterproofing Membrane", "1 m × 1 m/roll", 100,
                    "STP Limited", "APP-modified bitumen, 3 mm thickness", "PLACE-DC-TORONTO"),
            row("RM-006", "Roof Flashing Tape", "10 m/roll", 17,
                    "3M", "Self-adhesive, weather-resistant", "PLACE-WH-CENTRAL"),
            row("RM-029", "Roof Flashing Tape", "5 m/roll", 85,
                    "3M", "Self-adhesive, weather-resistant", "PLACE-RS-WEST"),
            row("RM-030", "Roof Flashing Tape", "2.5 m/roll", 43,
                    "3M", "Self-adhesive, weather-resistant", "PLACE-WH-LA"),
            row("RM-031", "Roof Flashing Tape", "1 m/roll", 59,
                    "3M", "Self-adhesive, weather-resistant", "PLACE-WH-ATLANTA"),
            row("RM-007", "Roofing Adhesive", "5 kg/container", 26,
                    "Pidilite", "Bonding adhesive for compatible roofing substrates", "PLACE-WH-CENTRAL"),
            row("RM-032", "Roofing Adhesive", "2.5 kg/container", 74,
                    "Pidilite", "Bonding adhesive for compatible roofing substrates", "PLACE-RS-EAST"),
            row("RM-033", "Roofing Adhesive", "1.25 kg/container", 96,
                    "Pidilite", "Bonding adhesive for compatible roofing substrates", "PLACE-DEPOT-HOUSTON"),
            row("RM-034", "Roofing Adhesive", "0.5 kg/container", 35,
                    "Pidilite", "Bonding adhesive for compatible roofing substrates", "PLACE-DEPOT-DENVER"),
            row("RM-008", "Cementitious Waterproofing Compound", "20 kg/bag", 63,
                    "Dr. Fixit", "Polymer-modified waterproofing system", "PLACE-WH-CENTRAL"),
            row("RM-035", "Cementitious Waterproofing Compound", "10 kg/bag", 18,
                    "Dr. Fixit", "Polymer-modified waterproofing system", "PLACE-RS-WEST"),
            row("RM-036", "Cementitious Waterproofing Compound", "5 kg/bag", 81,
                    "Dr. Fixit", "Polymer-modified waterproofing system", "PLACE-DEPOT-SEATTLE"),
            row("RM-037", "Cementitious Waterproofing Compound", "2 kg/bag", 49,
                    "Dr. Fixit", "Polymer-modified waterproofing system", "PLACE-WH-PHOENIX"),
            row("RM-009", "EPDM Rubber Washer", "100 pcs/pack", 70,
                    "Generic / OEM", "19 mm diameter, weather-resistant", "PLACE-WH-CENTRAL"),
            row("RM-014", "EPDM Rubber Washer", "50 pcs/pack", 24,
                    "Generic / OEM", "19 mm diameter, weather-resistant", "PLACE-RS-EAST"),
            row("RM-015", "EPDM Rubber Washer", "25 pcs/pack", 92,
                    "Generic / OEM", "19 mm diameter, weather-resistant", "PLACE-WH-MIAMI"),
            row("RM-016", "EPDM Rubber Washer", "10 pcs/pack", 37,
                    "Generic / OEM", "19 mm diameter, weather-resistant", "PLACE-WH-NYC"),
            row("RM-010", "Zinc-Aluminium Roofing Sheet", "3 m/sheet", 55,
                    "Tata BlueScope Steel", "0.5 mm thickness, coated steel", "PLACE-WH-CENTRAL"));
}
