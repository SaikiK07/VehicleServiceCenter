package com.vsc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny router: finds the handler whose method and path match the request.
 * A pattern like /api/jobs/{id}/parts captures {id} as a path parameter.
 */
public final class Router {

    /** One endpoint implementation. The lambda receives the decoded request. */
    public interface Handler {
        Object handle(ApiRequest request) throws Exception;
    }

    private static final class Route {
        final String method;
        final String[] pattern;
        final Handler handler;

        Route(String method, String path, Handler handler) {
            this.method = method;
            this.pattern = segments(path);
            this.handler = handler;
        }
    }

    private final List<Route> routes = new ArrayList<>();

    public Router get(String path, Handler handler) {
        routes.add(new Route("GET", path, handler));
        return this;
    }

    public Router post(String path, Handler handler) {
        routes.add(new Route("POST", path, handler));
        return this;
    }

    public Router put(String path, Handler handler) {
        routes.add(new Route("PUT", path, handler));
        return this;
    }

    public Object dispatch(String method, String path, Map<String, String> query, Map<String, Object> body)
            throws Exception {
        String[] parts = segments(path);
        for (Route route : routes) {
            if (!route.method.equals(method)) {
                continue;
            }
            Map<String, String> params = match(route.pattern, parts);
            if (params != null) {
                return route.handler.handle(new ApiRequest(params, query, body));
            }
        }
        throw ApiError.notFound("No API endpoint matches " + method + " " + path);
    }

    private static Map<String, String> match(String[] pattern, String[] parts) {
        if (pattern.length != parts.length) {
            return null;
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < pattern.length; i++) {
            String expected = pattern[i];
            if (expected.startsWith("{") && expected.endsWith("}")) {
                params.put(expected.substring(1, expected.length() - 1), parts[i]);
            } else if (!expected.equals(parts[i])) {
                return null;
            }
        }
        return params;
    }

    private static String[] segments(String path) {
        String clean = path.startsWith("/") ? path.substring(1) : path;
        if (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean.isEmpty() ? new String[0] : clean.split("/");
    }
}
