package com.viegym.backend.auth;

import com.viegym.backend.auth.dto.AuthSessionResponse;
import com.viegym.backend.auth.dto.LoginRequest;
import com.viegym.backend.auth.dto.OtpChallengeResponse;
import com.viegym.backend.auth.dto.OtpRequests;
import com.viegym.backend.auth.dto.OtpVerifyResponse;
import com.viegym.backend.auth.dto.PasswordRequests;
import com.viegym.backend.auth.dto.RefreshRequest;
import com.viegym.backend.auth.dto.RegisterRequest;
import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.ApiEnvelope;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API_specs §2 — chỉ phiên MOBILE_USER. Response có Cache-Control: no-store từ header mặc định của Spring
 * Security.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    static final String NEUTRAL_REGISTER = "Verification instructions have been sent if the address is eligible";
    static final String NEUTRAL_FORGOT = "If the address is eligible, a reset code has been sent";

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** PENDING + OTP REGISTER; không cấp token. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiEnvelope<OtpChallengeResponse> register(@Valid @RequestBody RegisterRequest request,
                                                      HttpServletRequest http) {
        return ApiEnvelope.ok(NEUTRAL_REGISTER, authService.register(request, clientIp(http)));
    }

    @PostMapping("/otp/verify")
    public OtpVerifyResponse verifyOtp(@Valid @RequestBody OtpRequests.Verify request, HttpServletRequest http) {
        return authService.verifyOtp(request, clientIp(http));
    }

    @PostMapping("/otp/resend")
    public OtpChallengeResponse resendOtp(@Valid @RequestBody OtpRequests.Resend request, HttpServletRequest http) {
        return authService.resendOtp(request, clientIp(http));
    }

    @PostMapping("/login")
    public AuthSessionResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, clientIp(http));
    }

    @PostMapping("/refresh")
    public AuthSessionResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request.refreshToken(), request.deviceInfo(), clientIp(http));
    }

    /**
     * Refresh token trong body là credential (không cần access token còn hạn), để app luôn đăng xuất được.
     * Idempotent.
     */
    @PostMapping("/logout")
    public ApiEnvelope<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
        return ApiEnvelope.ok(null);
    }

    /** Luôn 200 với thông điệp trung tính; data là challenge (thật hoặc mồi) hoặc null khi đang cooldown. */
    @PostMapping("/password/forgot")
    public ApiEnvelope<OtpChallengeResponse> forgotPassword(@Valid @RequestBody PasswordRequests.Forgot request,
                                                            HttpServletRequest http) {
        return ApiEnvelope.ok(NEUTRAL_FORGOT, authService.forgotPassword(request.email(), clientIp(http)));
    }

    /** Không cấp token: app quay về màn đăng nhập. */
    @PostMapping("/password/reset")
    public ApiEnvelope<Void> resetPassword(@Valid @RequestBody PasswordRequests.Reset request) {
        authService.resetPassword(request);
        return ApiEnvelope.ok(null);
    }

    @PostMapping("/password/change")
    public ApiEnvelope<Void> changePassword(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                           @Valid @RequestBody PasswordRequests.Change request,
                                           HttpServletRequest http) {
        authService.changePassword(currentUser, request, clientIp(http));
        return ApiEnvelope.ok(null);
    }

    // Không tự đọc X-Forwarded-For (client tự đặt được). Sau proxy (staging: nginx), Tomcat RemoteIpValve đã
    // thay remoteAddr bằng IP thật, chỉ khi request đến từ proxy tin cậy (infra/staging/compose.yaml).
    private static String clientIp(HttpServletRequest http) {
        return http.getRemoteAddr();
    }
}
