package com.viegym.backend.auth.dto;

import com.viegym.backend.auth.entity.AuthProvider;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.entity.UserRole;
import com.viegym.backend.auth.entity.UserStatus;
import java.util.UUID;

/** {@code AuthSession.user} (API_specs §2). Không bao giờ trả entity hay password_hash. */
public record AuthUserResponse(
    UUID id,
    String email,
    String displayName,
    UserRole role,
    UserStatus status,
    AuthProvider authProvider,
    Onboarding onboarding
) {
    public record Onboarding(boolean healthProfileCompleted, boolean equipmentCompleted) {
    }

    public static AuthUserResponse from(User user, Onboarding onboarding) {
        return new AuthUserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
            user.getStatus(), user.getAuthProvider(), onboarding);
    }
}
