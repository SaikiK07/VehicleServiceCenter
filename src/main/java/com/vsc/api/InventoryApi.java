package com.vsc.api;

import com.vsc.model.SparePart;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Endpoints for spare parts and stock. */
final class InventoryApi {

    private InventoryApi() {
        // route registration only
    }

    static void register(Router router, ApiContext ctx) {
        router.get("/api/parts", request -> {
            List<SparePart> parts = ctx.inventory.listAll();
            List<Object> rows = new ArrayList<>(parts.size());
            for (SparePart part : parts) {
                rows.add(ApiMapping.part(part));
            }
            return rows;
        });

        router.post("/api/parts", request ->
                ApiResponse.created(ApiMapping.part(ctx.inventory.addPart(readPart(request, null)))));

        router.put("/api/parts/{id}", request -> {
            int id = request.pathInt("id");
            SparePart existing = findPart(ctx, id);
            ctx.inventory.updatePart(readPart(request, existing));
            return ApiMapping.part(findPart(ctx, id));
        });

        router.post("/api/parts/{id}/receive", request -> {
            int id = request.pathInt("id");
            ctx.inventory.receiveStock(id, request.requiredInt("quantity"));
            return ApiMapping.part(findPart(ctx, id));
        });
    }

    private static SparePart findPart(ApiContext ctx, int id) throws Exception {
        for (SparePart part : ctx.inventory.listAll()) {
            if (part.getId() == id) {
                return part;
            }
        }
        throw ApiException.notFound("Spare part not found.");
    }

    /**
     * Builds a part from the request. On update, fields the caller left out keep
     * their current value instead of being reset to zero.
     */
    private static SparePart readPart(ApiRequest request, SparePart existing) {
        int id = existing == null ? 0 : existing.getId();
        String partNumber = request.text("partNumber");
        String name = request.text("name");
        BigDecimal price = request.decimal("unitPrice");
        Integer stock = request.integer("stockQty");
        Integer reorder = request.integer("reorderLevel");

        String currentNumber = existing == null ? null : existing.getPartNumber();
        String currentName = existing == null ? null : existing.getName();
        BigDecimal currentPrice = existing == null ? BigDecimal.ZERO : existing.getUnitPrice();
        int currentStock = existing == null ? 0 : existing.getStockQty();
        int currentReorder = existing == null ? 0 : existing.getReorderLevel();

        return new SparePart(id,
                partNumber != null ? partNumber : currentNumber,
                name != null ? name : currentName,
                price != null ? price : currentPrice,
                stock != null ? stock : currentStock,
                reorder != null ? reorder : currentReorder);
    }
}
