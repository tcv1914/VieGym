package com.viegym.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Dùng cho cả /auth/refresh và /auth/logout (logout bỏ qua deviceInfo). */
public record RefreshRequest(
    @NotBlank(message = "Thiếu refresh token")
    @Size(max = 128, message = "Refresh token không hợp lệ")
    String refreshToken,
    @Size(max = 255, message = "deviceInfo tối đa 255 ký tự") String deviceInfo
) {
    @Override
    public String toString() {
        return "RefreshRequest[***]";
    }
}
