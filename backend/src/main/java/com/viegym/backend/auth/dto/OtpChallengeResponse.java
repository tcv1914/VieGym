package com.viegym.backend.auth.dto;

import com.viegym.backend.auth.otp.OtpPurpose;
import com.viegym.backend.auth.otp.OtpService.Challenge;
import java.time.Instant;
import java.util.UUID;

public record OtpChallengeResponse(
    UUID challengeId,
    String maskedDestination,
    OtpPurpose purpose,
    Instant expiresAt,
    Instant resendAvailableAt
) {
    public static OtpChallengeResponse from(Challenge c) {
        return new OtpChallengeResponse(c.challengeId(), c.maskedDestination(), c.purpose(), c.expiresAt(),
            c.resendAvailableAt());
    }
}
