package com.sms.common.web;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;

/** The error body returned by every SMS service. */
public record ApiError(Instant timestamp, int status, String error, String message, String path,
        Map<String, String> errors) {

    public static ApiError of(HttpStatus status, String message, String path) {
        return new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message, path, Map.of());
    }

    public static ApiError of(HttpStatus status, String message, String path, Map<String, String> errors) {
        return new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message, path, errors);
    }

    /** Minimal JSON for places that run outside Spring MVC (filters). */
    public String toJson() {
        return "{\"timestamp\":\"" + timestamp + "\",\"status\":" + status + ",\"error\":\"" + escape(error)
                + "\",\"message\":\"" + escape(message) + "\",\"path\":\"" + escape(path) + "\"}";
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }
}
