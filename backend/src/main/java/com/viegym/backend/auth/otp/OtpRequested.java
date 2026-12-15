package com.viegym.backend.auth.otp;

import java.time.Duration;
import java.util.UUID;

/** Phát trong giao dịch tạo/gửi lại mã; email chỉ gửi sau khi mã đã commit. */
record OtpRequested(UUID challengeId, String email, OtpPurpose purpose, String code, Duration ttl) {
    // Không để mã/email lọt vào log nếu sự kiện bị in ra.
    @Override
    public String toString() {
        return "OtpRequested[challengeId=" + challengeId + ", purpose=" + purpose + "]";
    }
}
