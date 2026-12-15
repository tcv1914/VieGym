package com.viegym.backend.auth.dto;

import com.viegym.backend.auth.entity.SessionAudience;

/** {@code AuthSession} của API_specs §2: login, refresh, verify REGISTER. */
public record AuthSessionResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    SessionAudience audience,
    long expiresIn,
    AuthUserResponse user
) {
    @Override
    public String toString() {
        return "AuthSessionResponse[user=" + user.id() + ", audience=" + audience + "]";
    }
}
