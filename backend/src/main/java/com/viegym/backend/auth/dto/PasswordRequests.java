package com.viegym.backend.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/** /auth/password/* (API_specs §2). toString không in mật khẩu/proof. */
public final class PasswordRequests {
    private PasswordRequests() {
    }

    public record Forgot(
        @NotBlank(message = "Vui lòng nhập email")
        @Size(max = 254, message = "Email tối đa 254 ký tự")
        String email
    ) {
        public Forgot {
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record Reset(
        @NotBlank(message = "Thiếu resetProof")
        @Size(max = 128, message = "resetProof không hợp lệ")
        String resetProof,

        // BR-A02, như RegisterRequest; giới hạn 72 byte UTF-8 kiểm thêm ở service.
        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
        @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
        @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\p{Nd}).*$", message = "Mật khẩu cần ít nhất một chữ cái và một chữ số")
        String newPassword
    ) {
        @Override
        public String toString() {
            return "Reset[***]";
        }
    }

    public record Change(
        @NotBlank(message = "Vui lòng nhập mật khẩu hiện tại")
        @Size(max = 72, message = "Mật khẩu hiện tại không đúng")
        String currentPassword,

        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
        @Size(min = 8, max = 72, message = "Mật khẩu từ 8 đến 72 ký tự")
        @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\p{Nd}).*$", message = "Mật khẩu cần ít nhất một chữ cái và một chữ số")
        String newPassword
    ) {
        @Override
        public String toString() {
            return "Change[***]";
        }
    }
}
