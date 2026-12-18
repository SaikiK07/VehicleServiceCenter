package com.vsc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vehicle endpoints:
 *   GET  /api/vehicles?q=...&customerId=...
 *   POST /api/vehicles
 *   GET  /api/vehicles/{id}
 *   GET  /api/vehicles/{id}/jobs
 */
final class VehicleApi {

    private static final String SELECT_VEHICLE =
            "SELECT id, customer_id, registration_no, vehicle_type, make, model_name, "
                    + "model_year, number_of_doors, engine_capacity_cc FROM vehicles";

    private VehicleApi() {
    }

    static void register(Router router) {
        router.get("/api/vehicles", request -> list(request));
        router.post("/api/vehicles", request -> create(request));
        router.get("/api/vehicles/{id}", request -> get(request.pathInt("id")));
        router.get("/api/vehicles/{id}/jobs", request -> jobs(request.pathInt("id")));
    }

    /** Turns one row of the vehicles table into the JSON the frontend expects. */
    static Map<String, Object> vehicleJson(ResultSet rs, String customerName) throws SQLException {
        String type = rs.getString("vehicle_type");
        Map<String, Object> json = Json.obj(
                "id", rs.getInt("id"),
                "customerId", rs.getInt("customer_id"),
                "registrationNo", rs.getString("registration_no"),
                "vehicleType", type,
                "make", rs.getString("make"),
                "modelName", rs.getString("model_name"),
                "year", rs.getInt("model_year"),
                "customerName", customerName);

        if ("MOTORCYCLE".equals(type)) {
            json.put("engineCapacityCc", rs.getInt("engine_capacity_cc"));
        } else {
            json.put("numberOfDoors", rs.getInt("number_of_doors"));
        }
        return json;
    }

    private static Object list(ApiRequest request) throws SQLException {
        String keyword = request.query("q");
        Integer customerId = request.queryInt("customerId");
        String needle = keyword == null ? null : keyword.trim().toLowerCase(Locale.ROOT);

        try (Connection con = Database.getConnection()) {
            // Customer id -> name, used to show the owner next to each vehicle.
            Map<Integer, String> owners = new HashMap<>();
            try (PreparedStatement ps = con.prepareStatement("SELECT id, name FROM customers");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    owners.put(rs.getInt("id"), rs.getString("name"));
                }
            }

            String sql = SELECT_VEHICLE
                    + (customerId == null ? " ORDER BY registration_no" : " WHERE customer_id = ? ORDER BY registration_no");
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                if (customerId != null) {
                    ps.setInt(1, customerId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    List<Object> rows = new ArrayList<>();
                    while (rs.next()) {
                        String ownerName = owners.get(rs.getInt("customer_id"));
                        if (needle == null || matches(rs, ownerName, needle)) {
                            rows.add(vehicleJson(rs, ownerName));
                        }
                    }
                    return rows;
                }
            }
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        String type = request.text("vehicleType");
        String kind = type == null ? "CAR" : type.trim().toUpperCase(Locale.ROOT);
        boolean isMotorcycle = "MOTORCYCLE".equals(kind);

        int customerId = request.integer("customerId") == null ? 0 : request.integer("customerId");
        String registrationNo = normalize(request.text("registrationNo"));
        String make = Helpers.trim(request.text("make"));
        String modelName = Helpers.trim(request.text("modelName"));
        int year = request.integer("year") == null ? 0 : request.integer("year");
        int numberOfDoors = 0;
        int engineCapacityCc = 0;
        if (isMotorcycle) {
            engineCapacityCc = request.integer("engineCapacityCc") == null ? 0 : request.integer("engineCapacityCc");
        } else {
            numberOfDoors = request.integer("numberOfDoors") == null ? 4 : request.integer("numberOfDoors");
        }

        // Validation rules, in the same order as the original app.
        if (customerId <= 0) {
            throw ApiError.badRequest("customer", "Choose the customer who owns this vehicle.");
        }
        if (!Helpers.isValidRegistrationNo(registrationNo)) {
            throw ApiError.badRequest("registration",
                    "Registration number must be 4 to 16 characters, e.g. KA01AB1234.");
        }
        if (Helpers.isBlank(make) || make.length() > 50) {
            throw ApiError.badRequest("make", "Make is required (max 50 characters).");
        }
        if (Helpers.isBlank(modelName) || modelName.length() > 50) {
            throw ApiError.badRequest("model", "Model is required (max 50 characters).");
        }
        int newestYear = Year.now().getValue() + 1;
        if (year < 1980 || year > newestYear) {
            throw ApiError.badRequest("year", "Year must be between 1980 and " + newestYear + ".");
        }
        if (!isMotorcycle && (numberOfDoors < 2 || numberOfDoors > 7)) {
            throw ApiError.badRequest("doors", "A car has 2 to 7 doors.");
        }
        if (isMotorcycle && engineCapacityCc <= 0) {
            throw ApiError.badRequest("engine", "Engine capacity must be a positive number of cc.");
        }

        try (Connection con = Database.getConnection()) {
            String ownerName;
            try (PreparedStatement check = con.prepareStatement("SELECT name FROM customers WHERE id = ?")) {
                check.setInt(1, customerId);
                try (ResultSet rs = check.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("customer", "Save the customer before adding a vehicle to them.");
                    }
                    ownerName = rs.getString("name");
                }
            }

            try (PreparedStatement check = con.prepareStatement(
                    "SELECT id FROM vehicles WHERE registration_no = ?")) {
                check.setString(1, registrationNo);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        throw ApiError.badRequest("registration",
                                "Registration number " + registrationNo + " is already registered.");
                    }
                }
            }

            String vehicleType = isMotorcycle ? "MOTORCYCLE" : "CAR";
            int id;
            String sql = "INSERT INTO vehicles (customer_id, registration_no, vehicle_type, make, model_name, "
                    + "model_year, number_of_doors, engine_capacity_cc) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, customerId);
                ps.setString(2, registrationNo);
                ps.setString(3, vehicleType);
                ps.setString(4, make);
                ps.setString(5, modelName);
                ps.setInt(6, year);
                if (isMotorcycle) {
                    ps.setNull(7, Types.INTEGER);
                    ps.setInt(8, engineCapacityCc);
                } else {
                    ps.setInt(7, numberOfDoors);
                    ps.setNull(8, Types.INTEGER);
                }
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }

            Map<String, Object> json = Json.obj(
                    "id", id,
                    "customerId", customerId,
                    "registrationNo", registrationNo,
                    "vehicleType", vehicleType,
                    "make", make,
                    "modelName", modelName,
                    "year", year,
                    "customerName", ownerName);
            if (isMotorcycle) {
                json.put("engineCapacityCc", engineCapacityCc);
            } else {
                json.put("numberOfDoors", numberOfDoors);
            }
            return ApiResponse.created(json);
        }
    }

    private static Object get(int id) throws SQLException {
        try (Connection con = Database.getConnection()) {
            VehicleRow row = findById(con, id);
            if (row == null) {
                throw ApiError.notFound("Vehicle not found.");
            }
            Map<String, Object> json = row.json;
            json.put("jobs", JobApi.summariesForVehicle(con, id));
            return json;
        }
    }

    private static Object jobs(int id) throws SQLException {
        try (Connection con = Database.getConnection()) {
            return JobApi.summariesForVehicle(con, id);
        }
    }

    /** Small holder so get() can return the JSON and the owner details together. */
    private static final class VehicleRow {
        Map<String, Object> json;
    }

    private static VehicleRow findById(Connection con, int id) throws SQLException {
        String sql = "SELECT v.id, v.customer_id, v.registration_no, v.vehicle_type, v.make, v.model_name, "
                + "v.model_year, v.number_of_doors, v.engine_capacity_cc, c.name AS customer_name "
                + "FROM vehicles v LEFT JOIN customers c ON c.id = v.customer_id WHERE v.id = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                VehicleRow row = new VehicleRow();
                row.json = vehicleJson(rs, rs.getString("customer_name"));
                return row;
            }
        }
    }

    private static boolean matches(ResultSet rs, String ownerName, String needle) throws SQLException {
        return Helpers.containsIgnoreCase(rs.getString("registration_no"), needle)
                || Helpers.containsIgnoreCase(rs.getString("make"), needle)
                || Helpers.containsIgnoreCase(rs.getString("model_name"), needle)
                || Helpers.containsIgnoreCase(ownerName, needle);
    }

    /** "ka 01 ab 1234" becomes "KA01AB1234". */
    static String normalize(String registrationNo) {
        return registrationNo == null
                ? ""
                : registrationNo.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }
}
