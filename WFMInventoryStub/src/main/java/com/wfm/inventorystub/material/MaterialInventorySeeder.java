package com.wfm.inventorystub.material;

import com.wfm.inventorystub.material.MaterialCatalog.Material;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Inserts catalog materials that are not already stored. Existing quantities are left as they are,
 * so a restart does not put reserved or consumed stock back. A missing stock location is filled in.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class MaterialInventorySeeder implements ApplicationRunner {

    private final MaterialInventoryRepository materials;

    public MaterialInventorySeeder(MaterialInventoryRepository materials) {
        this.materials = materials;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (Material material : MaterialCatalog.materials()) {
            materials.insertMaterialIfAbsent(material);
            materials.fillMissingStockLocation(material);
        }
    }

    /** Test helper: drop reservations and put every catalog quantity back to its seed value. */
    public void restoreSeed() {
        materials.restoreSeedQuantities();
    }
}
