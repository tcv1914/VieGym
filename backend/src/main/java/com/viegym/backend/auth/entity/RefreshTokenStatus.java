package com.viegym.backend.auth.entity;

public enum RefreshTokenStatus {
    ACTIVE,
    /** Đã xoay vòng (replaced_by_token_id) hoặc đã thu hồi. */
    REVOKED,
    EXPIRED
}
