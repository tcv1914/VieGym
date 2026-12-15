package com.viegym.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {
    public static final String DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    // NULL chỉ với tài khoản social-only (đợt sau); LOCAL luôn có (CHECK users_local_password_check).
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_provider", nullable = false, length = 20)
    private AuthProvider authProvider;

    @Column(name = "provider_subject")
    private String providerSubject;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
    }

    private User(String email, String passwordHash, String fullName, UserRole role, UserStatus status, Instant now) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.status = status;
        this.authProvider = AuthProvider.LOCAL;
        this.timezone = DEFAULT_TIMEZONE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Đăng ký local: luôn USER + PENDING tới khi verify OTP; client không chọn được role/status. */
    public static User registerLocal(String email, String passwordHash, String fullName, Instant now) {
        return new User(email, passwordHash, fullName, UserRole.USER, UserStatus.PENDING, now);
    }

    /**
     * Chỉ dùng cho khởi tạo admin từ cấu hình máy chủ (docs/31 §2), không có API nâng vai trò.
     */
    public static User bootstrapAdmin(String email, String passwordHash, String fullName, Instant now) {
        User user = new User(email, passwordHash, fullName, UserRole.ADMIN, UserStatus.ACTIVE, now);
        user.emailVerifiedAt = now;
        return user;
    }

    // DEFAULT của cột không tự đổi khi UPDATE.
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    /** Hash đã mã hóa bởi PasswordEncoder; gọi trong giao dịch đã khóa dòng user. */
    public void changePassword(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    /** PENDING → ACTIVE sau khi verify OTP REGISTER. Gọi trong giao dịch đã khóa dòng user. */
    public void activate(Instant now) {
        this.status = UserStatus.ACTIVE;
        this.emailVerifiedAt = now;
    }

    public void recordLogin(Instant now) {
        this.lastLoginAt = now;
    }

    /**
     * Bản sao của user_profiles.display_name/timezone (docs/52 §5): code xác thực và "hôm nay theo timezone"
     * đọc ở đây; chỉ UserProfileService ghi, cùng giao dịch với user_profiles.
     */
    public void mirrorProfile(String displayName, String timezone) {
        this.fullName = displayName;
        this.timezone = timezone;
    }

    /**
     * Gọi trong giao dịch đã khóa dòng user; thu hồi phiên do service làm cùng giao dịch. Mở khóa tài khoản
     * chưa từng xác minh email trả về PENDING, không tự thành ACTIVE.
     */
    public void setLocked(boolean locked) {
        if (locked) {
            this.status = UserStatus.LOCKED;
        } else {
            this.status = emailVerifiedAt == null && authProvider == AuthProvider.LOCAL
                ? UserStatus.PENDING : UserStatus.ACTIVE;
        }
    }

    public boolean isLocked() {
        return status == UserStatus.LOCKED;
    }

    public boolean isPending() {
        return status == UserStatus.PENDING;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public AuthProvider getAuthProvider() {
        return authProvider;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public String getTimezone() {
        return timezone;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
