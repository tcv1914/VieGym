package com.viegym.backend.auth.otp;

/** API_specs §1.9 OtpPurpose; LOGIN_VERIFY để ngoài P0. Không dùng chéo purpose. */
public enum OtpPurpose {
    REGISTER,
    PASSWORD_RESET
}
