package com.vsc;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spare-part / inventory endpoints:
 *   GET  /api/parts
 *   POST /api/parts
 *   PUT  /api/parts/{id}
 *   POST /api/parts/{id}/receive
 */
final class PartApi {

    private static final String SELECT_PART =
            "SELECT id, part_number, name, unit_price, stock_qty, reorder_level FROM spare_parts";

    private PartApi() {
    }

    static void register(Router router) {
        router.get("/api/parts", request -> list());
        router.post("/api/parts", request -> create(request));
        router.put("/api/parts/{id}", request -> update(request.pathInt("id"), request));
        router.post("/api/parts/{id}/receive", request -> receive(request.pathInt("id"), request));
    }

    private static Object list() throws SQLException {
        String sql = SELECT_PART + " ORDER BY name";
        try (Connection con = Database.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(partJson(rs));
            }
            return rows;
        }
    }

    /** Parts at or below their reorder level. Used by the dashboard. */
    static List<Object> lowStock(Connection con) throws SQLException {
        String sql = SELECT_PART + " WHERE stock_qty <= reorder_level ORDER BY name";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(partJson(rs));
            }
            return rows;
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        Fields f = new Fields();
        f.partNumber = request.text("partNumber");
        f.name = request.text("name");
        f.unitPrice = request.decimal("unitPrice");
        f.stockQty = request.integer("stockQty") == null ? 0 : request.integer("stockQty");
        f.reorderLevel = request.integer("reorderLevel") == null ? 0 : request.integer("reorderLevel");
        if (f.unitPrice == null) {
            f.unitPrice = BigDecimal.ZERO;
        }
        cleanAndValidate(f);

        try (Connection con = Database.getConnection()) {
            try (PreparedStatement check = con.prepareStatement(
                    "SELECT id FROM spare_parts WHERE part_number = ?")) {
                check.setString(1, f.partNumber);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        throw ApiError.badRequest("partNumber",
                                "Part number " + f.partNumber + " already exists.");
                    }
                }
            }

            int id;
            String sql = "INSERT INTO spare_parts (part_number, name, unit_price, stock_qty, reorder_level) "
                    + "VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, f.partNumber);
                ps.setString(2, f.name);
                ps.setBigDecimal(3, f.unitPrice);
                ps.setInt(4, f.stockQty);
                ps.setInt(5, f.reorderLevel);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            return ApiResponse.created(toJson(id, f));
        }
    }

    private static Object update(int id, ApiRequest request) throws SQLException {
        try (Connection con = Database.getConnection()) {
            Fields existing = find(con, id);
            if (existing == null) {
                throw ApiError.notFound("Spare part not found.");
            }

            // Fields left out of the request keep their old value.
            Fields f = new Fields();
            String partNumber = request.text("partNumber");
            String name = request.text("name");
            BigDecimal price = request.decimal("unitPrice");
            Integer stock = request.integer("stockQty");
            Integer reorder = request.integer("reorderLevel");

            f.partNumber = partNumber != null ? partNumber : existing.partNumber;
            f.name = name != null ? name : existing.name;
            f.unitPrice = price != null ? price : existing.unitPrice;
            f.stockQty = stock != null ? stock : existing.stockQty;
            f.reorderLevel = reorder != null ? reorder : existing.reorderLevel;

            cleanAndValidate(f);

            String sql = "UPDATE spare_parts SET part_number = ?, name = ?, unit_price = ?, "
                    + "stock_qty = ?, reorder_level = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, f.partNumber);
                ps.setString(2, f.name);
                ps.setBigDecimal(3, f.unitPrice);
                ps.setInt(4, f.stockQty);
                ps.setInt(5, f.reorderLevel);
                ps.setInt(6, id);
                ps.executeUpdate();
            }
            return toJson(id, find(con, id));
        }
    }

    private static Object receive(int id, ApiRequest request) throws SQLException {
        int quantity = request.requiredInt("quantity");
        if (quantity <= 0) {
            throw ApiError.badRequest("quantity", "Received quantity must be more than zero.");
        }

        try (Connection con = Database.getConnection()) {
            if (find(con, id) == null) {
                throw ApiError.badRequest("part", "Choose a spare part first.");
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE spare_parts SET stock_qty = stock_qty + ? WHERE id = ?")) {
                ps.setInt(1, quantity);
                ps.setInt(2, id);
                ps.executeUpdate();
            }
            return toJson(id, find(con, id));
        }
    }

    // ------------------------------------------------------------------ helpers

    private static final class Fields {
        String partNumber;
        String name;
        BigDecimal unitPrice;
        int stockQty;
        int reorderLevel;
    }

    private static Fields find(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(SELECT_PART + " WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Fields f = new Fields();
                f.partNumber = rs.getString("part_number");
                f.name = rs.getString("name");
                f.unitPrice = rs.getBigDecimal("unit_price");
                f.stockQty = rs.getInt("stock_qty");
                f.reorderLevel = rs.getInt("reorder_level");
                return f;
            }
        }
    }

    private static Map<String, Object> partJson(ResultSet rs) throws SQLException {
        int stockQty = rs.getInt("stock_qty");
        int reorderLevel = rs.getInt("reorder_level");
        return Json.obj(
                "id", rs.getInt("id"),
                "partNumber", rs.getString("part_number"),
                "name", rs.getString("name"),
                "unitPrice", rs.getBigDecimal("unit_price"),
                "stockQty", stockQty,
                "reorderLevel", reorderLevel,
                "lowStock", stockQty <= reorderLevel);
    }

    private static Map<String, Object> toJson(int id, Fields f) {
        return Json.obj(
                "id", id,
                "partNumber", f.partNumber,
                "name", f.name,
                "unitPrice", f.unitPrice,
                "stockQty", f.stockQty,
                "reorderLevel", f.reorderLevel,
                "lowStock", f.stockQty <= f.reorderLevel);
    }

    private static void cleanAndValidate(Fields f) {
        f.partNumber = f.partNumber == null
                ? ""
                : f.partNumber.trim().toUpperCase(Locale.ROOT);
        f.name = Helpers.trim(f.name);

        if (Helpers.isBlank(f.partNumber) || f.partNumber.length() > 30) {
            throw ApiError.badRequest("partNumber", "Part number is required (max 30 characters).");
        }
        if (Helpers.isBlank(f.name) || f.name.length() > 100) {
            throw ApiError.badRequest("name", "Part name is required (max 100 characters).");
        }
        if (f.unitPrice == null || Helpers.isNegative(f.unitPrice)) {
            throw ApiError.badRequest("price", "Unit price cannot be negative.");
        }
        if (f.unitPrice.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw ApiError.badRequest("price", "Unit price is too large.");
        }
        if (f.stockQty < 0) {
            throw ApiError.badRequest("stock", "Stock cannot be negative.");
        }
        if (f.reorderLevel < 0) {
            throw ApiError.badRequest("reorder", "Reorder level cannot be negative.");
        }
    }
}
