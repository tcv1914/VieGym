package com.viegym.backend.common.web;

/** Envelope thành công theo API_specs.md §1.5. */
public record ApiEnvelope<T>(boolean success, String message, T data) {
    public static final String DEFAULT_MESSAGE = "OK";

    /** Thành công với thông điệp riêng (vd. thông điệp trung tính của /auth/register). */
    public static <T> ApiEnvelope<T> ok(String message, T data) {
        return new ApiEnvelope<>(true, message, data);
    }

    public static <T> ApiEnvelope<T> ok(T data) {
        return new ApiEnvelope<>(true, DEFAULT_MESSAGE, data);
    }
}
