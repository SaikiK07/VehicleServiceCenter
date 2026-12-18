package com.vsc;

/** Returned by handlers that need a status other than 200 (for example 201 Created). */
public final class ApiResponse {

    public final int status;
    public final Object body;

    public ApiResponse(int status, Object body) {
        this.status = status;
        this.body = body;
    }

    public static ApiResponse created(Object body) {
        return new ApiResponse(201, body);
    }
}
