package com.viegym.backend.auth.otp;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** viegym.otp.* — docs/51 D2. */
@Validated
@ConfigurationProperties("viegym.otp")
public record OtpProperties(
    @NotNull Duration codeTtl,
    @NotNull Duration resendCooldown,
    @Positive int maxAttempts,
    /** Số mã tối đa gửi tới một email trong {@link #sendWindow}. */
    @Positive int maxSendsPerDestination,
    /** Số mã tối đa một IP yêu cầu (mọi email) trong {@link #sendWindow}. */
    @Positive int maxSendsPerIp,
    @NotNull Duration sendWindow,
    /** Số lần verify sai tối đa từ một IP trong {@link #sendWindow} (chặn dò mã qua nhiều challenge). */
    @Positive int maxVerifyFailuresPerIp,
    @NotNull Duration resetProofTtl,
    @NotBlank String mailFrom
) {
}
