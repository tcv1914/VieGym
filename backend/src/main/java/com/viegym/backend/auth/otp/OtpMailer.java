package com.viegym.backend.auth.otp;

import java.time.Duration;

/** Kênh gửi OTP. Tách interface để test thay bằng bản giả, không gửi SMTP. */
public interface OtpMailer {
    void send(String to, OtpPurpose purpose, String code, Duration ttl);
}
