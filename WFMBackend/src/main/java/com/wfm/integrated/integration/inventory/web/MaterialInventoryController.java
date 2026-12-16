package com.wfm.integrated.integration.inventory.web;

import com.wfm.integrated.integration.inventory.MaterialInventoryClient;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** WFM-facing material search for the Reserve Materials pane. */
@RestController
@RequestMapping("/inventory")
public class MaterialInventoryController {

    private final MaterialInventoryClient materialClient;

    public MaterialInventoryController(MaterialInventoryClient materialClient) {
        this.materialClient = materialClient;
    }

    /**
     * {@code GET /inventory/materials/search} — available materials (quantity &gt; 0) whose id and/or
     * name contain the given values, case-insensitively. {@code city} keeps materials whose stock
     * location is an inventory place in that city. Omit all to list all available materials.
     */
    @GetMapping("/materials/search")
    public MaterialSearchResponse searchMaterials(
            @RequestParam(required = false) String materialId,
            @RequestParam(required = false) String materialName,
            @RequestParam(required = false) String city) {
        List<MaterialDto> items = materialClient.searchMaterials(materialId, materialName, city);
        return new MaterialSearchResponse(items, items.size());
    }

    public record MaterialSearchResponse(List<MaterialDto> items, long total) {}
}
