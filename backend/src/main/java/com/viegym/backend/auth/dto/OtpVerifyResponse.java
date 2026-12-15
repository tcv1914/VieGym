package com.viegym.backend.auth.dto;

import com.viegym.backend.auth.otp.OtpPurpose;

/** REGISTER: {@code session} có, {@code resetProof} null. PASSWORD_RESET: ngược lại. */
public record OtpVerifyResponse(boolean verified, OtpPurpose purpose, AuthSessionResponse session, String resetProof) {
    @Override
    public String toString() {
        return "OtpVerifyResponse[purpose=" + purpose + "]";
    }
}
