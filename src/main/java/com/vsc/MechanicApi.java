package com.vsc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mechanic endpoints:
 *   GET  /api/mechanics?active=true
 *   POST /api/mechanics
 *   PUT  /api/mechanics/{id}
 */
final class MechanicApi {

    private MechanicApi() {
    }

    static void register(Router router) {
        router.get("/api/mechanics", request -> list(request));
        router.post("/api/mechanics", request -> create(request));
        router.put("/api/mechanics/{id}", request -> update(request.pathInt("id"), request));
    }

    private static Object list(ApiRequest request) throws SQLException {
        boolean activeOnly = "true".equalsIgnoreCase(request.query("active"));
        String sql = "SELECT id, name, phone, specialization, active FROM mechanics"
                + (activeOnly ? " WHERE active = 1" : "")
                + " ORDER BY name";

        try (Connection con = Database.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(mechanicJson(rs));
            }
            return rows;
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        String name = Helpers.trim(request.text("name"));
        String phone = Helpers.trim(request.text("phone"));
        String specialization = Helpers.trim(request.text("specialization"));
        boolean active = readActive(request, true);
        validate(name, phone, specialization);

        try (Connection con = Database.getConnection()) {
            int id;
            String sql = "INSERT INTO mechanics (name, phone, specialization, active) VALUES (?, ?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, phone);
                ps.setString(3, specialization);
                ps.setBoolean(4, active);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            return ApiResponse.created(Json.obj(
                    "id", id,
                    "name", name,
                    "phone", phone,
                    "specialization", specialization,
                    "active", active));
        }
    }

    private static Object update(int id, ApiRequest request) throws SQLException {
        try (Connection con = Database.getConnection()) {
            Boolean existingActive = findActive(con, id);
            if (existingActive == null) {
                throw ApiError.notFound("Mechanic not found.");
            }

            String name = Helpers.trim(request.text("name"));
            String phone = Helpers.trim(request.text("phone"));
            String specialization = Helpers.trim(request.text("specialization"));
            boolean active = readActive(request, existingActive);
            validate(name, phone, specialization);

            String sql = "UPDATE mechanics SET name = ?, phone = ?, specialization = ?, active = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, name);
                ps.setString(2, phone);
                ps.setString(3, specialization);
                ps.setBoolean(4, active);
                ps.setInt(5, id);
                ps.executeUpdate();
            }

            String select = "SELECT id, name, phone, specialization, active FROM mechanics WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(select)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return mechanicJson(rs);
                }
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, Object> mechanicJson(ResultSet rs) throws SQLException {
        return Json.obj(
                "id", rs.getInt("id"),
                "name", rs.getString("name"),
                "phone", rs.getString("phone"),
                "specialization", rs.getString("specialization"),
                "active", rs.getBoolean("active"));
    }

    private static Boolean findActive(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT active FROM mechanics WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBoolean("active") : null;
            }
        }
    }

    /** If "active" is left out of the request, keep the current value. */
    private static boolean readActive(ApiRequest request, boolean current) {
        Object raw = request.body().get("active");
        return raw == null ? current : !"false".equalsIgnoreCase(String.valueOf(raw));
    }

    private static void validate(String name, String phone, String specialization) {
        if (!Helpers.isValidName(name)) {
            throw ApiError.badRequest("name", "Name must be 2 to 80 characters.");
        }
        if (phone != null && !phone.isEmpty() && !Helpers.isValidPhone(phone)) {
            throw ApiError.badRequest("phone", "Phone must contain 7 to 15 digits.");
        }
        if (specialization != null && specialization.length() > 80) {
            throw ApiError.badRequest("specialization", "Specialization is too long (max 80).");
        }
    }
}
