package com.resolveiq.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.resolveiq.config.RequestIdFilter;
import java.time.Instant;
import java.util.Map;
import org.slf4j.MDC;

/** The single envelope used by every JSON endpoint, for success and failure alike. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ApiError error, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, Instant.now());
    }

    public static ApiResponse<Void> failure(String code, String message) {
        return failure(code, message, null);
    }

    public static ApiResponse<Void> failure(String code, String message, Map<String, String> fieldErrors) {
        return new ApiResponse<>(false, null,
                new ApiError(code, message, fieldErrors, MDC.get(RequestIdFilter.MDC_KEY)), Instant.now());
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ApiError(String code, String message, Map<String, String> fieldErrors, String requestId) {
    }
}
