package com.vsc;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GET /api/dashboard - one request that returns everything the overview screen needs:
 * counts, money totals, jobs per status, recent jobs, unpaid invoices and low stock.
 */
final class DashboardApi {

    private DashboardApi() {
    }

    static void register(Router router) {
        router.get("/api/dashboard", request -> dashboard());
    }

    private static Object dashboard() throws SQLException {
        try (Connection con = Database.getConnection()) {
            List<Object> jobs = JobApi.summaries(con);
            List<Object> invoices = InvoiceApi.summaries(con);
            List<Object> lowStock = PartApi.lowStock(con);

            int customers = count(con, "SELECT COUNT(*) FROM customers");
            int vehicles = count(con, "SELECT COUNT(*) FROM vehicles");
            int activeMechanics = count(con, "SELECT COUNT(*) FROM mechanics WHERE active = 1");

            // Jobs per status, plus how many are still open (not DELIVERED).
            Map<String, Integer> byStatus = new LinkedHashMap<>();
            byStatus.put("RECEIVED", 0);
            byStatus.put("IN_PROGRESS", 0);
            byStatus.put("COMPLETED", 0);
            byStatus.put("DELIVERED", 0);

            int openJobs = 0;
            for (Object row : jobs) {
                String status = (String) ((Map<?, ?>) row).get("status");
                byStatus.merge(status, 1, Integer::sum);
                if (!"DELIVERED".equals(status)) {
                    openJobs++;
                }
            }

            // Money totals and outstanding invoices.
            BigDecimal invoiced = BigDecimal.ZERO;
            BigDecimal collected = BigDecimal.ZERO;
            int unpaidInvoices = 0;
            List<Object> outstandingRows = new ArrayList<>();

            for (Object row : invoices) {
                Map<?, ?> invoice = (Map<?, ?>) row;
                BigDecimal total = (BigDecimal) invoice.get("total");
                if (total == null) {
                    total = BigDecimal.ZERO;
                }
                BigDecimal paid = (BigDecimal) invoice.get("paid");
                if (paid == null) {
                    paid = BigDecimal.ZERO;
                }
                invoiced = invoiced.add(total);
                collected = collected.add(paid);
                if (total.compareTo(paid) > 0) {
                    unpaidInvoices++;
                }
                BigDecimal outstanding = (BigDecimal) invoice.get("outstanding");
                if (outstanding != null && outstanding.compareTo(BigDecimal.ZERO) > 0) {
                    outstandingRows.add(row);
                }
            }

            List<Object> statusRows = new ArrayList<>();
            for (Map.Entry<String, Integer> entry : byStatus.entrySet()) {
                statusRows.add(Json.obj("status", entry.getKey(), "count", entry.getValue()));
            }

            List<Object> recentJobs = new ArrayList<>(jobs.subList(0, Math.min(6, jobs.size())));
            List<Object> unpaidRows = new ArrayList<>(
                    outstandingRows.subList(0, Math.min(5, outstandingRows.size())));

            return Json.obj(
                    "counts", Json.obj(
                            "customers", customers,
                            "vehicles", vehicles,
                            "jobs", jobs.size(),
                            "openJobs", openJobs,
                            "invoices", invoices.size(),
                            "unpaidInvoices", unpaidInvoices,
                            "lowStockParts", lowStock.size(),
                            "mechanics", activeMechanics),
                    "money", Json.obj(
                            "invoiced", invoiced,
                            "collected", collected,
                            "outstanding", invoiced.subtract(collected)),
                    "jobsByStatus", statusRows,
                    "recentJobs", recentJobs,
                    "outstandingInvoices", unpaidRows,
                    "lowStock", lowStock);
        }
    }

    private static int count(Connection con, String sql) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
