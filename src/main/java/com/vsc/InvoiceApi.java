package com.vsc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Invoice and payment endpoints:
 *   GET  /api/invoices?status=&q=
 *   POST /api/invoices
 *   GET  /api/invoices/{id}
 *   POST /api/invoices/{id}/payments
 *
 * Invoice formula:
 *   subtotal  = labour total + parts total
 *   taxable   = subtotal - discount
 *   taxAmount = taxable * taxPercent / 100
 *   total     = taxable + taxAmount
 *
 * Payment status is always derived from the payments:
 *   nothing paid = UNPAID, part paid = PARTIALLY_PAID, total reached = PAID.
 */
final class InvoiceApi {

    private static final String INVOICE_SELECT =
            "SELECT i.id, i.job_card_id, i.labor_total, i.parts_total, i.discount, i.tax_amount, i.total, "
                    + "i.payment_status, i.created_on, "
                    + "v.registration_no, c.name AS customer_name, j.status AS job_status "
                    + "FROM invoices i "
                    + "LEFT JOIN job_cards j ON j.id = i.job_card_id "
                    + "LEFT JOIN vehicles v ON v.id = j.vehicle_id "
                    + "LEFT JOIN customers c ON c.id = v.customer_id ";

    private InvoiceApi() {
    }

    static void register(Router router) {
        router.get("/api/invoices", request -> list(request));
        router.post("/api/invoices", request -> create(request));
        router.get("/api/invoices/{id}", request -> detail(request.pathInt("id")));
        router.post("/api/invoices/{id}/payments", request -> addPayment(request.pathInt("id"), request));
    }

    // ------------------------------------------------------------------ endpoints

    private static Object list(ApiRequest request) throws SQLException {
        String status = request.query("status");
        String keyword = request.query("q");

        try (Connection con = Database.getConnection()) {
            List<Object> rows = summaries(con);

            if (status != null) {
                rows.removeIf(row -> !status.equalsIgnoreCase(
                        String.valueOf(((Map<?, ?>) row).get("paymentStatus"))));
            }
            if (keyword != null) {
                String needle = keyword.trim().toLowerCase(Locale.ROOT);
                rows.removeIf(row -> {
                    Map<?, ?> map = (Map<?, ?>) row;
                    return !contains(map.get("registrationNo"), needle)
                            && !contains(map.get("customerName"), needle)
                            && !String.valueOf(map.get("id")).equals(needle);
                });
            }
            return rows;
        }
    }

    private static Object create(ApiRequest request) throws SQLException {
        int jobCardId = request.requiredInt("jobCardId");
        BigDecimal discountInput = request.decimal("discount");
        BigDecimal taxInput = request.decimal("taxPercent");
        BigDecimal discount = discountInput == null ? BigDecimal.ZERO : discountInput;
        BigDecimal taxPercent = taxInput == null ? BigDecimal.ZERO : taxInput;

        try (Connection con = Database.getConnection()) {
            String jobStatus;
            try (PreparedStatement ps = con.prepareStatement("SELECT status FROM job_cards WHERE id = ?")) {
                ps.setInt(1, jobCardId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw ApiError.badRequest("job", "Job card not found.");
                    }
                    jobStatus = rs.getString("status");
                }
            }
            if (!"COMPLETED".equals(jobStatus) && !"DELIVERED".equals(jobStatus)) {
                throw ApiError.badRequest("job",
                        "The job must be COMPLETED before an invoice can be generated.");
            }
            if (findInvoiceIdByJob(con, jobCardId) != null) {
                throw ApiError.badRequest("invoice", "This job already has an invoice.");
            }

            BigDecimal laborTotal = scalar(con,
                    "SELECT COALESCE(SUM(agreed_price), 0) FROM job_services WHERE job_card_id = ?", jobCardId);
            BigDecimal partsTotal = scalar(con,
                    "SELECT COALESCE(SUM(quantity * unit_price), 0) FROM job_parts WHERE job_card_id = ?", jobCardId);

            // All amounts are rounded to 2 decimals before calculating.
            BigDecimal labor = Helpers.round2(laborTotal);
            BigDecimal parts = Helpers.round2(partsTotal);
            BigDecimal off = Helpers.round2(discount);
            BigDecimal percent = Helpers.round2(taxPercent);

            if (Helpers.isNegative(labor) || Helpers.isNegative(parts)) {
                throw ApiError.badRequest("amount", "Job totals cannot be negative.");
            }
            if (Helpers.isNegative(off)) {
                throw ApiError.badRequest("discount", "Discount cannot be negative.");
            }
            BigDecimal subtotal = Helpers.addMoney(labor, parts);
            if (off.compareTo(subtotal) > 0) {
                throw ApiError.badRequest("discount",
                        "Discount cannot be more than the subtotal " + subtotal + ".");
            }
            if (Helpers.isNegative(percent) || percent.compareTo(BigDecimal.valueOf(100)) > 0) {
                throw ApiError.badRequest("tax", "Tax percentage must be between 0 and 100.");
            }

            BigDecimal taxable = Helpers.subtractMoney(subtotal, off);
            BigDecimal taxAmount = Helpers.multiplyMoney(taxable, percent)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal total = Helpers.addMoney(taxable, taxAmount);

            int invoiceId;
            String sql = "INSERT INTO invoices (job_card_id, labor_total, parts_total, discount, "
                    + "tax_amount, total, payment_status) VALUES (?, ?, ?, ?, ?, ?, 'UNPAID')";
            try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, jobCardId);
                ps.setBigDecimal(2, labor);
                ps.setBigDecimal(3, parts);
                ps.setBigDecimal(4, off);
                ps.setBigDecimal(5, taxAmount);
                ps.setBigDecimal(6, total);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    invoiceId = keys.getInt(1);
                }
            }
            return ApiResponse.created(detail(con, invoiceId));
        }
    }

    private static Object detail(int invoiceId) throws SQLException {
        try (Connection con = Database.getConnection()) {
            return detail(con, invoiceId);
        }
    }

    private static Object addPayment(int invoiceId, ApiRequest request) throws SQLException {
        // Parse the method first, then the amount (same order as the original app).
        String rawMethod = request.text("method");
        String method = parseMethod(rawMethod);
        BigDecimal amount = request.requiredDecimal("amount");
        String reference = request.text("reference");

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiError.badRequest("amount", "Payment amount must be more than zero.");
        }
        BigDecimal paidNow = amount.setScale(2, RoundingMode.HALF_UP);

        try (Connection con = Database.getConnection()) {
            con.setAutoCommit(false); // payment row + invoice status must succeed together
            try {
                BigDecimal total;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT total FROM invoices WHERE id = ?")) {
                    ps.setInt(1, invoiceId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw ApiError.badRequest("invoice", "Invoice not found.");
                        }
                        total = rs.getBigDecimal("total");
                    }
                }

                BigDecimal alreadyPaid = Helpers.round2(paidSum(con, invoiceId));
                BigDecimal remaining = Helpers.subtractMoney(total, alreadyPaid);
                if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    throw ApiError.badRequest("amount", "This invoice is already fully paid.");
                }
                if (paidNow.compareTo(remaining) > 0) {
                    throw ApiError.badRequest("amount",
                            "Payment is more than the outstanding amount " + remaining + ".");
                }

                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO payments (invoice_id, amount, method, reference) VALUES (?, ?, ?, ?)")) {
                    ps.setInt(1, invoiceId);
                    ps.setBigDecimal(2, paidNow);
                    ps.setString(3, method);
                    ps.setString(4, Helpers.trim(reference));
                    ps.executeUpdate();
                }

                BigDecimal newPaid = Helpers.addMoney(alreadyPaid, paidNow);
                String status = deriveStatus(total, newPaid);
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE invoices SET payment_status = ? WHERE id = ?")) {
                    ps.setString(1, status);
                    ps.setInt(2, invoiceId);
                    ps.executeUpdate();
                }

                con.commit();
            } catch (SQLException | ApiError e) {
                con.rollback();
                throw e;
            } finally {
                try {
                    con.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // connection is closed right after this anyway
                }
            }
            return detail(con, invoiceId);
        }
    }

    // ------------------------------------------------------------------ shared helpers (used by JobApi and DashboardApi)

    /** All invoices, newest first, with paid and outstanding amounts. */
    static List<Object> summaries(Connection con) throws SQLException {
        Map<Integer, BigDecimal> paidTotals = paidTotals(con);
        try (PreparedStatement ps = con.prepareStatement(INVOICE_SELECT + "ORDER BY i.created_on DESC");
             ResultSet rs = ps.executeQuery()) {
            List<Object> rows = new ArrayList<>();
            while (rs.next()) {
                int id = rs.getInt("id");
                BigDecimal paid = paidTotals.getOrDefault(id, BigDecimal.ZERO);
                rows.add(invoiceJson(rs, paid));
            }
            return rows;
        }
    }

    /** The invoice summary for a job, or null when the job has no invoice yet. */
    static Map<String, Object> summaryByJob(Connection con, int jobCardId) throws SQLException {
        Integer invoiceId = findInvoiceIdByJob(con, jobCardId);
        if (invoiceId == null) {
            return null;
        }
        return loadSummary(con, invoiceId);
    }

    // ------------------------------------------------------------------ private helpers

    /** Full invoice detail: summary + payments list + the job it belongs to. */
    private static Map<String, Object> detail(Connection con, int invoiceId) throws SQLException {
        Map<String, Object> json = loadSummary(con, invoiceId);
        if (json == null) {
            throw ApiError.notFound("Invoice not found.");
        }

        List<Object> paymentRows = new ArrayList<>();
        String sql = "SELECT id, invoice_id, amount, method, reference, paid_on "
                + "FROM payments WHERE invoice_id = ? ORDER BY paid_on";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    paymentRows.add(Json.obj(
                            "id", rs.getInt("id"),
                            "invoiceId", rs.getInt("invoice_id"),
                            "amount", rs.getBigDecimal("amount"),
                            "method", rs.getString("method"),
                            "reference", rs.getString("reference"),
                            "paidOn", rs.getObject("paid_on", LocalDateTime.class)));
                }
            }
        }
        json.put("payments", paymentRows);

        int jobCardId = (Integer) json.get("jobCardId");
        Map<String, Object> job = JobApi.jobDetail(con, jobCardId);
        job.remove("invoice");
        json.put("job", job);
        return json;
    }

    private static Map<String, Object> loadSummary(Connection con, int invoiceId) throws SQLException {
        BigDecimal paid = paidSum(con, invoiceId);
        try (PreparedStatement ps = con.prepareStatement(INVOICE_SELECT + "WHERE i.id = ?")) {
            ps.setInt(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return invoiceJson(rs, paid);
            }
        }
    }

    private static Map<String, Object> invoiceJson(ResultSet rs, BigDecimal paid) throws SQLException {
        BigDecimal total = rs.getBigDecimal("total");
        BigDecimal settled = paid == null ? BigDecimal.ZERO : paid;
        return Json.obj(
                "id", rs.getInt("id"),
                "jobCardId", rs.getInt("job_card_id"),
                "laborTotal", rs.getBigDecimal("labor_total"),
                "partsTotal", rs.getBigDecimal("parts_total"),
                "discount", rs.getBigDecimal("discount"),
                "taxAmount", rs.getBigDecimal("tax_amount"),
                "total", total,
                "paid", settled,
                "outstanding", total.subtract(settled),
                "paymentStatus", rs.getString("payment_status"),
                "createdOn", rs.getObject("created_on", LocalDateTime.class),
                "registrationNo", rs.getString("registration_no"),
                "customerName", rs.getString("customer_name"),
                "jobStatus", rs.getString("job_status"));
    }

    /** Sum of every payment for one invoice; zero when there are none. */
    private static BigDecimal paidSum(Connection con, int invoiceId) throws SQLException {
        BigDecimal sum = BigDecimal.ZERO;
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT amount FROM payments WHERE invoice_id = ?")) {
            ps.setInt(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sum = sum.add(rs.getBigDecimal("amount"));
                }
            }
        }
        return sum;
    }

    /** Paid amount per invoice, one grouped query for the invoice list. */
    private static Map<Integer, BigDecimal> paidTotals(Connection con) throws SQLException {
        Map<Integer, BigDecimal> totals = new HashMap<>();
        String sql = "SELECT invoice_id, COALESCE(SUM(amount), 0) AS paid FROM payments GROUP BY invoice_id";
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                totals.put(rs.getInt("invoice_id"), rs.getBigDecimal("paid"));
            }
        }
        return totals;
    }

    private static Integer findInvoiceIdByJob(Connection con, int jobCardId) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT id FROM invoices WHERE job_card_id = ?")) {
            ps.setInt(1, jobCardId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt("id") : null;
            }
        }
    }

    private static BigDecimal scalar(Connection con, String sql, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    private static String parseMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            throw ApiError.badRequest("method", "Choose CASH, UPI or CARD.");
        }
        String method = raw.trim().toUpperCase(Locale.ROOT);
        if (!method.equals("CASH") && !method.equals("UPI") && !method.equals("CARD")) {
            throw ApiError.badRequest("method", "Unknown payment method: " + raw + ".");
        }
        return method;
    }

    private static String deriveStatus(BigDecimal total, BigDecimal paid) {
        BigDecimal invoiceTotal = Helpers.round2(total);
        BigDecimal paidSoFar = Helpers.round2(paid);
        if (paidSoFar.compareTo(BigDecimal.ZERO) <= 0) {
            return "UNPAID";
        }
        return paidSoFar.compareTo(invoiceTotal) >= 0 ? "PAID" : "PARTIALLY_PAID";
    }

    private static boolean contains(Object value, String needle) {
        return value != null && String.valueOf(value).toLowerCase(Locale.ROOT).contains(needle);
    }
}
