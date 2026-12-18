package com.vsc;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One simple error type for the whole API.
 *
 * Controllers throw it when input is bad (400), something is missing (404)
 * or a rule says no (409). ApiServer catches it and turns it into JSON:
 * { "error": "...", "field": "..." }
 */
public class ApiError extends RuntimeException {

    public final int status;
    public final String field;
    public final Map<String, Object> extra = new LinkedHashMap<>();

    public ApiError(int status, String field, String message) {
        super(message);
        this.status = status;
        this.field = field;
    }

    public static ApiError badRequest(String field, String message) {
        return new ApiError(400, field, message);
    }

    public static ApiError notFound(String message) {
        return new ApiError(404, null, message);
    }

    /** Adds one extra JSON field to the error response. */
    public ApiError with(String key, Object value) {
        extra.put(key, value);
        return this;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("error", getMessage());
        json.put("field", field);
        json.putAll(extra);
        return json;
    }
}
