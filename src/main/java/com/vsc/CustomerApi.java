package com.vsc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Customer endpoints:
 *   GET  /api/customers?q=...
 *   POST /api/customers
 *   GET  /api/customers/{id}
 *   PUT  /api/customers/{id}
 */
final class CustomerApi {

    private CustomerApi() {
    }

    static void register(Router router) {
        router.get("/api/customers", request -> list(request));
        router.post("/api/customers", request -> create(request));
        router.get("/api/customers/{id}", request -> get(request.pathInt("id")));
        router.put("/api/customers/{id}", request -> update(request.pathInt("id"), request));
    }

    private static Object list(ApiRequest request) throws SQLException {
        String keyword = request.query("q");
        String pattern = "%" + (keyword == null ? "" : keyword.trim()) + "%";

        String sql = "SELECT c.id, c.name, c.phone, c.email, c.address, c.created_on, "
                + "(SELECT COUNT(*) FROM vehicles v WHERE v.customer_id = c.id) AS vehicle_count "
                + "FROM customers c WHERE c.name LIKE ? OR c.phone LIKE ? ORDER BY c.name";

        try (Connection con = Database.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                List<Object> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(customerJson(rs, rs.getInt("vehicle_count")));
                }
                return rows;
            }
        }
    }

    private static Object get(int id) throws SQLException {
        String sql = "SELECT id, name, phone, email, address, created_on FROM customers WHERE id = ?";
        try (Connection con = Database.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw ApiError.notFound("Customer not found.");
                }
                Map<String, Object> json = customerJson(rs, 0);
                String customerName = rs.getString("name");

                List<Object> vehicles = new ArrayList<>();
                String vehicleSql = "SELECT id, customer_id, registration_no, vehicle_type, make, model_name, "
                        + "model_year, number_of_doors, engine_capacity_cc "
                        + "FROM vehicles WHERE customer_id = ? ORDER BY registration_no";
                try (PreparedStatement vps = con.prepareStatement(vehicleSql)) {
                    vps.setInt(1, id);
                    try (ResultSet vrs = vps.executeQuery()) {
                        while (vrs.next()) {
                            vehicles.add(VehicleApi.vehicleJson(vrs, customerName));
                        }
                    }
                }
                json.put("vehicles", vehicles);
                return json;
            }
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        Fields f = readValidFields(request);

        try (Connection con = Database.getConnection()) {
            // One phone number per customer.
            try (PreparedStatement check = con.prepareStatement("SELECT name FROM customers WHERE phone = ?")) {
                check.setString(1, f.phone);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        throw ApiError.badRequest("phone",
                                "A customer with this phone number already exists: " + rs.getString("name"));
                    }
                }
            }

            int id;
            String insertSql = "INSERT INTO customers (name, phone, email, address) VALUES (?, ?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, f.name);
                ps.setString(2, f.phone);
                ps.setString(3, f.email);
                ps.setString(4, f.address);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }

            return ApiResponse.created(Json.obj(
                    "id", id,
                    "name", f.name,
                    "phone", f.phone,
                    "email", f.email,
                    "address", f.address,
                    "createdOn", null,
                    "vehicleCount", 0));
        }
    }

    private static Object update(int id, ApiRequest request) throws SQLException {
        try (Connection con = Database.getConnection()) {
            if (!exists(con, id)) {
                throw ApiError.notFound("Customer not found.");
            }

            Fields f = readValidFields(request);

            // The same phone may belong to this customer, but not to a different one.
            try (PreparedStatement check = con.prepareStatement(
                    "SELECT id, name FROM customers WHERE phone = ?")) {
                check.setString(1, f.phone);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next() && rs.getInt("id") != id) {
                        throw ApiError.badRequest("phone",
                                "This phone number belongs to " + rs.getString("name") + ".");
                    }
                }
            }

            String updateSql = "UPDATE customers SET name = ?, phone = ?, email = ?, address = ? WHERE id = ?";
            try (PreparedStatement ps = con.prepareStatement(updateSql)) {
                ps.setString(1, f.name);
                ps.setString(2, f.phone);
                ps.setString(3, f.email);
                ps.setString(4, f.address);
                ps.setInt(5, id);
                ps.executeUpdate();
            }

            String sql = "SELECT c.id, c.name, c.phone, c.email, c.address, c.created_on, "
                    + "(SELECT COUNT(*) FROM vehicles v WHERE v.customer_id = c.id) AS vehicle_count "
                    + "FROM customers c WHERE c.id = ?";
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return customerJson(rs, rs.getInt("vehicle_count"));
                }
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static boolean exists(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id FROM customers WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static Map<String, Object> customerJson(ResultSet rs, int vehicleCount) throws SQLException {
        return Json.obj(
                "id", rs.getInt("id"),
                "name", rs.getString("name"),
                "phone", rs.getString("phone"),
                "email", rs.getString("email"),
                "address", rs.getString("address"),
                "createdOn", rs.getObject("created_on", LocalDateTime.class),
                "vehicleCount", vehicleCount);
    }

    private static final class Fields {
        String name;
        String phone;
        String email;
        String address;
    }

    /** Trims the text and checks every customer field. */
    private static Fields readValidFields(ApiRequest request) {
        Fields f = new Fields();
        f.name = Helpers.trim(request.text("name"));
        f.phone = Helpers.trim(request.text("phone"));
        f.email = Helpers.trim(request.text("email"));
        f.address = Helpers.trim(request.text("address"));

        if (!Helpers.isValidName(f.name)) {
            throw ApiError.badRequest("name", "Name must be 2 to 80 characters.");
        }
        if (!Helpers.isValidPhone(f.phone)) {
            throw ApiError.badRequest("phone", "Phone must contain 7 to 15 digits.");
        }
        if (f.email != null && !f.email.isEmpty() && !Helpers.isValidEmail(f.email)) {
            throw ApiError.badRequest("email", "E-mail looks invalid, e.g. name@example.com.");
        }
        if (f.address != null && f.address.length() > 255) {
            throw ApiError.badRequest("address", "Address must be at most 255 characters.");
        }
        return f;
    }
}
