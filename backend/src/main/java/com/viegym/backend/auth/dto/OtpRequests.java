package com.viegym.backend.auth.dto;

import com.viegym.backend.auth.otp.OtpPurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public final class OtpRequests {
    private OtpRequests() {
    }

    public record Verify(
        @NotNull(message = "Thiếu challengeId") UUID challengeId,
        @NotNull(message = "Thiếu purpose") OtpPurpose purpose,
        @NotBlank(message = "Vui lòng nhập mã")
        @Pattern(regexp = "^\\d{6}$", message = "Mã gồm 6 chữ số")
        String code
    ) {
        public Verify {
            code = code == null ? null : code.strip();
        }

        @Override
        public String toString() {
            return "Verify[challengeId=" + challengeId + ", purpose=" + purpose + "]";
        }
    }

    public record Resend(
        @NotNull(message = "Thiếu challengeId") UUID challengeId,
        @NotNull(message = "Thiếu purpose") OtpPurpose purpose
    ) {
    }
}
