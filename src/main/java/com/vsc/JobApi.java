package com.vsc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Job card endpoints - the centre of the workshop workflow.
 *
 *   GET  /api/jobs?status=&q=
 *   POST /api/jobs
 *   GET  /api/jobs/{id}
 *   POST /api/jobs/{id}/mechanic
 *   POST /api/jobs/{id}/status
 *   POST /api/jobs/{id}/services
 *   POST /api/jobs/{id}/parts
 *
 * Rules:
 *   - status moves one step forward only: RECEIVED -> IN_PROGRESS -> COMPLETED -> DELIVERED
 *   - a mechanic must exist and be active
 *   - adding a part deducts stock and saves the line in one transaction
 *   - a DELIVERED job cannot be edited any more
 */
final class JobApi {

    private static final String JOB_SELECT =
            "SELECT j.id, j.vehicle_id, j.mechanic_id, j.complaint, j.status, j.received_on, j.completed_on, "
                    + "v.registration_no, v.make, v.model_name, v.vehicle_type, "
                    + "c.id AS customer_id, c.name AS customer_name, c.phone AS customer_phone, "
                    + "m.name AS mechanic_name "
                    + "FROM job_cards j "
                    + "LEFT JOIN vehicles v ON v.id = j.vehicle_id "
                    + "LEFT JOIN customers c ON c.id = v.customer_id "
                    + "LEFT JOIN mechanics m ON m.id = j.mechanic_id ";

    private JobApi() {
    }

    static void register(Router router) {
        router.get("/api/jobs", request -> list(request));
        router.post("/api/jobs", request -> open(request));
        router.get("/api/jobs/{id}", request -> detail(request.pathInt("id")));
        router.post("/api/jobs/{id}/mechanic", request -> assignMechanic(request.pathInt("id"), request));
        router.post("/api/jobs/{id}/status", request -> changeStatus(request.pathInt("id"), request));
        router.post("/api/jobs/{id}/services", request -> addService(request.pathInt("id"), request));
        router.post("/api/jobs/{id}/parts", request -> addPart(request.pathInt("id"), request));
    }

    // ------------------------------------------------------------------ endpoints

    private static Object list(ApiRequest request) throws SQLException {
        String status = request.query("status");
        String keyword = request.query("q");

        try (Connection con = Database.getConnection()) {
            List<Object> rows = summaries(con);

            if (status != null) {
                String wanted = parseStatus(status);
                rows.removeIf(row -> !wanted.equals(((Map<?, ?>) row).get("status")));
            }
            if (keyword != null) {
                String needle = keyword.trim().toLowerCase(Locale.ROOT);
                rows.removeIf(row -> !matches((Map<?, ?>) row, needle));
            }
            return rows;
        }
    }

    private static Object open(ApiRequest request) throws SQLException {
        int vehicleId = request.requiredInt("vehicleId");
        String complaint = request.text("complaint");
        String text = Helpers.trim(complaint);

        if (vehicleId <= 0) {
            throw ApiError.badRequest("vehicle", "Choose the vehicle that came in for service.");
        }
        if (Helpers.isBlank(text) || text.length() > 2000) {
            throw ApiError.badRequest("complaint", "Describe the customer complaint (max 2000 characters).");
        }

        try (Connection con = Database.getConnection()) {
            try (PreparedStatement check = con.prepareStatement("SELECT id FROM vehicles WHERE id = ?")) {
                check.setInt(1, vehicleId);
                try (ResultSet rs = check.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("vehicle", "That vehicle is not registered.");
                    }
                }
            }

            int id;
            String sql = "INSERT INTO job_cards (vehicle_id, mechanic_id, complaint, status) "
                    + "VALUES (?, NULL, ?, 'RECEIVED')";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, vehicleId);
                ps.setString(2, text);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getInt(1);
                }
            }
            return ApiResponse.created(jobDetail(con, id));
        }
    }

    private static Object detail(int id) throws SQLException {
        try (Connection con = Database.getConnection()) {
            return jobDetail(con, id);
        }
    }

    private static Object assignMechanic(int id, ApiRequest request) throws SQLException {
        int mechanicId = request.requiredInt("mechanicId");

        try (Connection con = Database.getConnection()) {
            requireJobExists(con, id);

            String name;
            boolean active;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT name, active FROM mechanics WHERE id = ?")) {
                ps.setInt(1, mechanicId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("mechanic", "Choose a mechanic from the list.");
                    }
                    name = rs.getString("name");
                    active = rs.getBoolean("active");
                }
            }
            if (!active) {
                throw ApiError.badRequest("mechanic", name + " is not active any more.");
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE job_cards SET mechanic_id = ? WHERE id = ?")) {
                ps.setInt(1, mechanicId);
                ps.setInt(2, id);
                ps.executeUpdate();
            }
            return jobDetail(con, id);
        }
    }

    private static Object changeStatus(int id, ApiRequest request) throws SQLException {
        String target = request.text("status");
        // A bad status name is reported straight away, before looking up the job.
        String requested = (target == null || target.isBlank()) ? null : parseStatus(target);

        try (Connection con = Database.getConnection()) {
            String current;
            LocalDateTime completedOn;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT status, completed_on FROM job_cards WHERE id = ?")) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("job", "Job card not found.");
                    }
                    current = rs.getString("status");
                    completedOn = rs.getObject("completed_on", LocalDateTime.class);
                }
            }

            String next;
            if (requested == null) {
                // "Advance one step" button: move to the next status automatically.
                next = nextStatus(current);
                if (next == null) {
                    throw new ApiError(409, "status",
                            "Job is already " + current + " and cannot move further")
                            .with("current", current)
                            .with("requested", null);
                }
            } else {
                // Explicit target status: only the immediate next step is allowed.
                if (!requested.equals(nextStatus(current))) {
                    throw new ApiError(409, "status",
                            "Cannot move job status from " + current + " to " + requested)
                            .with("current", current)
                            .with("requested", requested);
                }
                next = requested;
            }

            LocalDateTime newCompletedOn = "COMPLETED".equals(next) ? LocalDateTime.now() : completedOn;
            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE job_cards SET status = ?, completed_on = ? WHERE id = ?")) {
                ps.setString(1, next);
                if (newCompletedOn == null) {
                    ps.setNull(2, Types.TIMESTAMP);
                } else {
                    ps.setObject(2, newCompletedOn);
                }
                ps.setInt(3, id);
                ps.executeUpdate();
            }
            return jobDetail(con, id);
        }
    }

    private static Object addService(int id, ApiRequest request) throws SQLException {
        int serviceId = request.requiredInt("serviceId");
        BigDecimal agreedPrice = request.decimal("agreedPrice");

        try (Connection con = Database.getConnection()) {
            requireChangeableJob(con, id);

            BigDecimal basePrice;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT base_price FROM services WHERE id = ?")) {
                ps.setInt(1, serviceId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("service", "Choose a service from the catalogue.");
                    }
                    basePrice = rs.getBigDecimal("base_price");
                }
            }

            BigDecimal price = agreedPrice == null ? basePrice : agreedPrice;
            if (Helpers.isNegative(price)) {
                throw ApiError.badRequest("price", "Agreed price cannot be negative.");
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO job_services (job_card_id, service_id, agreed_price) VALUES (?, ?, ?)")) {
                ps.setInt(1, id);
                ps.setInt(2, serviceId);
                ps.setBigDecimal(3, price);
                ps.executeUpdate();
            }
            return jobDetail(con, id);
        }
    }

    private static Object addPart(int id, ApiRequest request) throws SQLException {
        int partId = request.requiredInt("partId");
        int quantity = request.requiredInt("quantity");

        if (quantity <= 0) {
            throw ApiError.badRequest("quantity", "Quantity must be more than zero.");
        }

        try (Connection con = Database.getConnection()) {
            con.setAutoCommit(false); // start a transaction
            try {
                requireChangeableJob(con, id);

                String partName;
                int stockQty;
                BigDecimal unitPrice;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT name, stock_qty, unit_price FROM spare_parts WHERE id = ?")) {
                    ps.setInt(1, partId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ApiError.badRequest("part", "Choose a spare part first.");
                        }
                        partName = rs.getString("name");
                        stockQty = rs.getInt("stock_qty");
                        unitPrice = rs.getBigDecimal("unit_price");
                    }
                }

                if (quantity > stockQty) {
                    throw insufficientStock(partName, quantity, stockQty);
                }

                // The database checks the stock again when it updates, so two
                // requests at the same time can never take the last unit twice.
                int updated;
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE spare_parts SET stock_qty = stock_qty - ? WHERE id = ? AND stock_qty >= ?")) {
                    ps.setInt(1, quantity);
                    ps.setInt(2, partId);
                    ps.setInt(3, quantity);
                    updated = ps.executeUpdate();
                }
                if (updated != 1) {
                    throw insufficientStock(partName, quantity, stockQty);
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO job_parts (job_card_id, part_id, quantity, unit_price) VALUES (?, ?, ?, ?)")) {
                    ps.setInt(1, id);
                    ps.setInt(2, partId);
                    ps.setInt(3, quantity);
                    ps.setBigDecimal(4, unitPrice);
                    ps.executeUpdate();
                }

                con.commit(); // stock deduction + job line are saved together
            } catch (SQLException | ApiError e) {
                con.rollback(); // any failure undoes both
                throw e;
            } finally {
                try {
                    con.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // connection is closed right after this anyway
                }
            }
            return jobDetail(con, id);
        }
    }

    // ------------------------------------------------------------------ shared helpers

    /** All jobs, newest first, as JSON maps. */
    static List<Object> summaries(Connection con) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(JOB_SELECT + "ORDER BY j.received_on DESC");
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(jobJson(rs));
            }
            return rows;
        }
    }

    /** Service history of one vehicle, newest first. */
    static List<Object> summariesForVehicle(Connection con, int vehicleId) throws SQLException {
        String sql = JOB_SELECT + "WHERE j.vehicle_id = ? ORDER BY j.received_on DESC";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, vehicleId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Object> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(jobJson(rs));
                }
                return rows;
            }
        }
    }

    /** One job with its service lines, part lines, totals and invoice (or invoice: null). */
    static Map<String, Object> jobDetail(Connection con, int jobCardId) throws SQLException {
        Map<String, Object> json;
        try (PreparedStatement ps = con.prepareStatement(JOB_SELECT + "WHERE j.id = ?")) {
            ps.setInt(1, jobCardId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw ApiError.notFound("Job card not found.");
                }
                json = jobJson(rs);
            }
        }

        BigDecimal laborTotal = BigDecimal.ZERO;
        List<Object> services = new ArrayList<>();
        String serviceSql = "SELECT js.id, js.service_id, s.name AS service_name, js.agreed_price "
                + "FROM job_services js JOIN services s ON s.id = js.service_id "
                + "WHERE js.job_card_id = ? ORDER BY js.id";
        try (PreparedStatement ps = con.prepareStatement(serviceSql)) {
            ps.setInt(1, jobCardId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal agreedPrice = rs.getBigDecimal("agreed_price");
                    laborTotal = laborTotal.add(agreedPrice);
                    services.add(Json.obj(
                            "id", rs.getInt("id"),
                            "serviceId", rs.getInt("service_id"),
                            "serviceName", rs.getString("service_name"),
                            "agreedPrice", agreedPrice,
                            "lineTotal", agreedPrice));
                }
            }
        }

        BigDecimal partsTotal = BigDecimal.ZERO;
        List<Object> parts = new ArrayList<>();
        String partSql = "SELECT jp.id, jp.part_id, p.part_number, p.name AS part_name, jp.quantity, jp.unit_price "
                + "FROM job_parts jp JOIN spare_parts p ON p.id = jp.part_id "
                + "WHERE jp.job_card_id = ? ORDER BY jp.id";
        try (PreparedStatement ps = con.prepareStatement(partSql)) {
            ps.setInt(1, jobCardId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int quantity = rs.getInt("quantity");
                    BigDecimal unitPrice = rs.getBigDecimal("unit_price");
                    BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity))
                            .setScale(2, RoundingMode.HALF_UP);
                    partsTotal = partsTotal.add(lineTotal);
                    parts.add(Json.obj(
                            "id", rs.getInt("id"),
                            "partId", rs.getInt("part_id"),
                            "partNumber", rs.getString("part_number"),
                            "partName", rs.getString("part_name"),
                            "quantity", quantity,
                            "unitPrice", unitPrice,
                            "lineTotal", lineTotal));
                }
            }
        }

        json.put("services", services);
        json.put("parts", parts);
        json.put("laborTotal", laborTotal);
        json.put("partsTotal", partsTotal);
        json.put("jobTotal", laborTotal.add(partsTotal));
        json.put("invoice", InvoiceApi.summaryByJob(con, jobCardId));
        return json;
    }

    // ------------------------------------------------------------------ private helpers

    private static Map<String, Object> jobJson(ResultSet rs) throws SQLException {
        String status = rs.getString("status");
        String registrationNo = rs.getString("registration_no");
        boolean hasVehicle = registrationNo != null;

        String vehicleType = null;
        String vehicleLabel = null;
        if (hasVehicle) {
            vehicleType = "MOTORCYCLE".equals(rs.getString("vehicle_type")) ? "MOTORCYCLE" : "CAR";
            vehicleLabel = rs.getString("make") + " " + rs.getString("model_name");
        }

        return Json.obj(
                "id", rs.getInt("id"),
                "vehicleId", rs.getInt("vehicle_id"),
                "mechanicId", rs.getInt("mechanic_id"),
                "complaint", rs.getString("complaint"),
                "status", status,
                "nextStatus", nextStatus(status),
                "receivedOn", rs.getObject("received_on", LocalDateTime.class),
                "completedOn", rs.getObject("completed_on", LocalDateTime.class),
                "registrationNo", registrationNo,
                "vehicleLabel", vehicleLabel,
                "vehicleType", vehicleType,
                "customerId", rs.getObject("customer_id", Integer.class),
                "customerName", rs.getString("customer_name"),
                "customerPhone", rs.getString("customer_phone"),
                "mechanicName", rs.getString("mechanic_name"));
    }

    /** The only status this one may move to, or null for DELIVERED. */
    private static String nextStatus(String status) {
        return switch (status) {
            case "RECEIVED" -> "IN_PROGRESS";
            case "IN_PROGRESS" -> "COMPLETED";
            case "COMPLETED" -> "DELIVERED";
            default -> null;
        };
    }

    private static String parseStatus(String raw) {
        String clean = raw.trim().toUpperCase(Locale.ROOT);
        if (!clean.equals("RECEIVED") && !clean.equals("IN_PROGRESS")
                && !clean.equals("COMPLETED") && !clean.equals("DELIVERED")) {
            throw ApiError.badRequest("status", "Unknown job status: " + raw + ".");
        }
        return clean;
    }

    private static void requireJobExists(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id FROM job_cards WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw ApiError.badRequest("job", "Job card not found.");
                }
            }
        }
    }

    private static void requireChangeableJob(Connection con, int id) throws SQLException {
        String status;
        try (PreparedStatement ps = con.prepareStatement("SELECT status FROM job_cards WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw ApiError.badRequest("job", "Job card not found.");
                }
                status = rs.getString("status");
            }
        }
        if ("DELIVERED".equals(status)) {
            throw ApiError.badRequest("job", "This job is already delivered and cannot be edited.");
        }
    }

    private static ApiError insufficientStock(String partName, int requested, int available) {
        return new ApiError(409, "quantity",
                "Insufficient stock for " + partName + ": requested " + requested + ", available " + available)
                .with("partName", partName)
                .with("requested", requested)
                .with("available", available);
    }

    private static boolean matches(Map<?, ?> row, String needle) {
        return contains(row.get("registrationNo"), needle)
                || contains(row.get("customerName"), needle)
                || contains(row.get("complaint"), needle)
                || String.valueOf(row.get("id")).equals(needle);
    }

    private static boolean contains(Object value, String needle) {
        return value != null && String.valueOf(value).toLowerCase(Locale.ROOT).contains(needle);
    }
}
