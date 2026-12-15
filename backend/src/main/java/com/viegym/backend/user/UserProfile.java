package com.viegym.backend.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** database.md §4.5 (PK UUID). Tạo lười ở PUT /users/me đầu tiên; chưa có dòng thì đọc từ users. */
@Entity
@Table(name = "user_profiles")
public class UserProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    /** Luôn null tới đợt media. */
    @Column(name = "avatar_media_id")
    private UUID avatarMediaId;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(nullable = false, length = 10)
    private String locale;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserProfile() {
    }

    public UserProfile(UUID userId, String displayName, String timezone, String locale, Instant now) {
        this.userId = userId;
        this.displayName = displayName;
        this.timezone = timezone;
        this.locale = locale;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String displayName, String timezone, String locale, Instant now) {
        this.displayName = displayName;
        this.timezone = timezone;
        this.locale = locale;
        this.updatedAt = now;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getTimezone() {
        return timezone;
    }

    public String getLocale() {
        return locale;
    }
}
