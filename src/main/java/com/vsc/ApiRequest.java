package com.vsc;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Everything a handler needs to read from one HTTP request:
 * path parameters (/jobs/{id}), query parameters (?q=...) and the JSON body.
 */
public final class ApiRequest {

    private final Map<String, String> pathParams;
    private final Map<String, String> query;
    private final Map<String, Object> body;

    public ApiRequest(Map<String, String> pathParams, Map<String, String> query, Map<String, Object> body) {
        this.pathParams = pathParams;
        this.query = query;
        this.body = body;
    }

    /** Reads a numeric path parameter such as {id}. */
    public int pathInt(String name) {
        String raw = pathParams.get(name);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException | NullPointerException e) {
            throw ApiError.badRequest(name, "Expected a numeric id in the URL.");
        }
    }

    public String query(String name) {
        String value = query.get(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public Integer queryInt(String name) {
        String raw = query(name);
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException e) {
            throw ApiError.badRequest(name, "Expected a numeric id in the query string.");
        }
    }

    public Map<String, Object> body() {
        return body;
    }

    public String text(String key) {
        return Json.text(body, key);
    }

    public Integer integer(String key) {
        return Json.integer(body, key);
    }

    public BigDecimal decimal(String key) {
        return Json.decimal(body, key);
    }

    public int requiredInt(String key) {
        Integer value = integer(key);
        if (value == null) {
            throw ApiError.badRequest(key, "This value is required.");
        }
        return value;
    }

    public BigDecimal requiredDecimal(String key) {
        BigDecimal value = decimal(key);
        if (value == null) {
            throw ApiError.badRequest(key, "This value is required.");
        }
        return value;
    }
}
