package com.viegym.backend.auth.entity;

public enum UserStatus {
    /** Đã đăng ký, chưa xác minh email bằng OTP: không được cấp token. */
    PENDING,
    ACTIVE,
    LOCKED
}
