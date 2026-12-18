package com.vsc;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Service catalogue endpoints (the workshop's labour charges):
 *   GET  /api/services
 *   POST /api/services
 */
final class ServiceApi {

    private ServiceApi() {
    }

    static void register(Router router) {
        router.get("/api/services", request -> list());
        router.post("/api/services", request -> create(request));
    }

    private static Object list() throws SQLException {
        String sql = "SELECT id, name, details, base_price FROM services ORDER BY name";
        try (Connection con = Database.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(Json.obj(
                        "id", rs.getInt("id"),
                        "name", rs.getString("name"),
                        "details", rs.getString("details"),
                        "basePrice", rs.getBigDecimal("base_price")));
            }
            return rows;
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        String name = Helpers.trim(request.text("name"));
        String details = Helpers.trim(request.text("details"));
        BigDecimal price = request.decimal("basePrice");
        if (price == null) {
            price = BigDecimal.ZERO;
        }

        if (Helpers.isBlank(name) || name.length() > 100) {
            throw ApiError.badRequest("name", "Service name is required (max 100 characters).");
        }
        if (details != null && details.length() > 255) {
            throw ApiError.badRequest("details", "Details are too long (max 255).");
        }
        if (Helpers.isNegative(price)) {
            throw ApiError.badRequest("price", "Base price cannot be negative.");
        }

        try (Connection con = Database.getConnection()) {
            int id;
            String sql = "INSERT INTO services (name, details, base_price) VALUES (?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, details);
                ps.setBigDecimal(3, price);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            Map<String, Object> json = Json.obj(
                    "id", id,
                    "name", name,
                    "details", details,
                    "basePrice", price);
            return ApiResponse.created(json);
        }
    }
}
