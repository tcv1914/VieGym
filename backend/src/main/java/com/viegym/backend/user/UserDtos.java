package com.viegym.backend.user;

import com.viegym.backend.auth.dto.AuthUserResponse.Onboarding;
import com.viegym.backend.auth.entity.AuthProvider;
import com.viegym.backend.auth.entity.UserRole;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** API_specs.md §3 GET/PUT /users/me. */
public final class UserDtos {
    private UserDtos() {
    }

    /** {@code avatar} luôn null tới đợt media. */
    public record MeResponse(UUID id, String email, String displayName, Avatar avatar, String timezone,
                             String locale, UserRole role, AuthProvider authProvider, Onboarding onboarding) {
    }

    public record Avatar(UUID mediaId, String accessUrl, Instant expiresAt) {
    }

    /**
     * Cập nhật từng phần: field null/vắng = giữ nguyên. Không nhận email/role/status/health field (bị bỏ qua).
     * {@code avatarMediaId} khác null bị từ chối tới đợt media. {@code timezone} phải là IANA region ID (kiểm ở
     * service).
     */
    public record UpdateMeRequest(
        @Size(min = 1, max = 120, message = "Tên hiển thị từ 1 đến 120 ký tự")
        String displayName,

        @Null(message = "Ảnh đại diện chưa được hỗ trợ")
        UUID avatarMediaId,

        @Size(max = 64, message = "Timezone tối đa 64 ký tự")
        String timezone,

        @Pattern(regexp = "^[a-z]{2,3}(-[A-Z]{2})?$", message = "Locale dạng vi-VN")
        String locale
    ) {
        public UpdateMeRequest {
            displayName = displayName == null ? null : displayName.strip();
            timezone = timezone == null ? null : timezone.strip();
        }
    }
}
