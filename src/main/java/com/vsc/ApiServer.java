package com.vsc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The HTTP server. It reads JSON requests, sends them to the right handler,
 * and sends the handler's result back as JSON.
 *
 * All the actual database work lives in the *Api classes
 * (CustomerApi, VehicleApi, JobApi, ...).
 */
public final class ApiServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 8080;
    public static final String APP_NAME = "Vehicle Service Center";
    public static final String VERSION = "1.1.0";
    public static final String BUILD_STAGE = "Complete - redesigned UI, React frontend, Java HTTP API, MySQL storage";

    private static final int MAX_BODY_BYTES = 1_048_576;

    private final HttpServer server;
    private final ExecutorService workers;
    private final int port;

    public ApiServer(int port) throws IOException {
        this.port = port;

        // Only listen on this computer. The app has no login, so it should not be on the network.
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        this.workers = Executors.newFixedThreadPool(8);
        this.server.setExecutor(workers);

        Router router = new Router();

        router.get("/api/health", request -> Json.obj(
                "status", "ok",
                "app", APP_NAME,
                "version", VERSION,
                "stage", BUILD_STAGE,
                "database", Database.describeTarget()));

        DashboardApi.register(router);
        CustomerApi.register(router);
        VehicleApi.register(router);
        MechanicApi.register(router);
        ServiceApi.register(router);
        PartApi.register(router);
        JobApi.register(router);
        InvoiceApi.register(router);

        server.createContext("/api", exchange -> handleApi(exchange, router));
        server.createContext("/", exchange -> StaticFiles.serve(exchange));
    }

    public void start() {
        server.start();
    }

    public String url() {
        return "http://localhost:" + port;
    }

    @Override
    public void close() {
        server.stop(0);
        workers.shutdownNow();
    }

    // ------------------------------------------------------------------ request handling

    private static void handleApi(HttpExchange exchange, Router router) throws IOException {
        addCors(exchange);

        // Browsers send OPTIONS before cross-origin requests; just answer "ok".
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        int status = 200;
        Object payload;

        try {
            String body = readBody(exchange);
            Map<String, Object> json = parseBody(body);

            Object result = router.dispatch(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    queryOf(exchange),
                    json);

            if (result instanceof ApiResponse response) {
                status = response.status;
                payload = response.body;
            } else {
                payload = result;
            }
        } catch (ApiError e) {
            // Our own friendly errors: 400 validation, 404 not found, 409 rule conflict.
            status = e.status;
            payload = e.toJson();
        } catch (SQLException e) {
            // The technical SQL message goes to the server log, not to the browser.
            logError(exchange, e);
            status = 503;
            payload = error("The database is unavailable. Check that MySQL is running "
                    + "and that application.properties is correct.", null);
        } catch (Exception e) {
            logError(exchange, e);
            status = 500;
            payload = error("Unexpected server error. Check the server log for details.", null);
        }

        send(exchange, status, payload);
    }

    private static Map<String, Object> parseBody(String body) {
        if (body.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return Json.parseObject(body);
        } catch (RuntimeException e) {
            throw ApiError.badRequest(null, "The request body is not valid JSON.");
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        byte[] bytes;
        try (InputStream in = exchange.getRequestBody()) {
            bytes = in.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (bytes.length > MAX_BODY_BYTES) {
            throw new ApiError(413, null, "The request body is too large.");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static Map<String, String> queryOf(HttpExchange exchange) {
        Map<String, String> query = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isBlank()) {
            return query;
        }
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            String key = equals < 0 ? pair : pair.substring(0, equals);
            String value = equals < 0 ? "" : pair.substring(equals + 1);
            query.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return query;
    }

    private static void send(HttpExchange exchange, int status, Object payload) throws IOException {
        if (status == 204 || payload == null) {
            exchange.sendResponseHeaders(status == 200 ? 204 : status, -1);
            exchange.close();
            return;
        }
        byte[] bytes = Json.write(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static Map<String, Object> error(String message, String field) {
        return Json.obj("error", message == null ? "Request failed." : message, "field", field);
    }

    private static void logError(HttpExchange exchange, Exception e) {
        System.err.println("API error on " + exchange.getRequestMethod() + " "
                + exchange.getRequestURI().getPath() + ": " + e);
        e.printStackTrace();
    }

    // ------------------------------------------------------------------ CORS

    /** Only the local dev server / app itself may call the API from a browser. */
    private static void addCors(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (!isLocalOrigin(origin)) {
            return;
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
        exchange.getResponseHeaders().add("Vary", "Origin");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        exchange.getResponseHeaders().set("Access-Control-Max-Age", "86400");
    }

    private static boolean isLocalOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return false;
        }
        try {
            String host = URI.create(origin).getHost();
            if (host == null) {
                return false;
            }
            return host.equalsIgnoreCase("localhost")
                    || host.equalsIgnoreCase("127.0.0.1")
                    || host.equalsIgnoreCase("::1")
                    || host.equalsIgnoreCase("[::1]");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
