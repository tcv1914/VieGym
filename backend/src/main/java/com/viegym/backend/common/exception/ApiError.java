package com.viegym.backend.common.exception;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Body lỗi theo API_specs.md §1.5. {@code data} là null, trừ khi lỗi có thông tin bổ sung
 * (ví dụ {@code workoutLogId}, {@code retryAfterSeconds}) thì các trường đó nằm trong {@code data}.
 */
public record ApiError(
    boolean success,
    String code,
    String message,
    Map<String, Object> data,
    List<FieldIssue> errors,
    String correlationId,
    Instant timestamp
) {
    public record FieldIssue(String field, String code, String message) {
    }

    public static ApiError of(String code, String message, String correlationId) {
        return new ApiError(false, code, message, null, List.of(), correlationId, Instant.now());
    }
}
