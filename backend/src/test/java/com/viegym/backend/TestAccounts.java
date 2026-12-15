package com.viegym.backend;

import com.viegym.backend.auth.SessionService;
import com.viegym.backend.auth.SessionService.IssuedSession;
import com.viegym.backend.auth.repository.UserRepository;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Tạo tài khoản cho test không thuộc luồng định danh. Đăng ký thật cần OTP (docs/51 3A), nên tài khoản dùng
 * chung được ghi thẳng vào DB ở trạng thái ACTIVE đã xác minh; luồng đăng ký/OTP được kiểm ở test auth.
 */
public final class TestAccounts {
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder(4);
    private static final Map<String, String> HASHES = new ConcurrentHashMap<>();

    private TestAccounts() {
    }

    /** USER + ACTIVE + LOCAL, đăng nhập được qua /api/v1/auth/login. */
    public static void signUp(JdbcTemplate jdbc, String email, String password, String displayName) {
        insert(jdbc, email, password, displayName, "USER");
    }

    /** ADMIN + ACTIVE; không đăng nhập được qua /auth/login (403 ADMIN_WEB_ONLY), dùng {@link #adminWebSession}. */
    public static void createAdmin(JdbcTemplate jdbc, String email, String password, String displayName) {
        insert(jdbc, email, password, displayName, "ADMIN");
    }

    /**
     * Phiên ADMIN_WEB cho test API admin — cùng {@link SessionService#startAdminWeb} mà /admin/auth/login (3B)
     * sẽ dùng sau khi kiểm mật khẩu.
     */
    public static IssuedSession adminWebSession(SessionService sessions, UserRepository users, String email) {
        return sessions.startAdminWeb(users.findByEmail(email.trim().toLowerCase(Locale.ROOT)).orElseThrow(),
            "test", "127.0.0.1");
    }

    private static void insert(JdbcTemplate jdbc, String email, String password, String displayName, String role) {
        String hash = HASHES.computeIfAbsent(password, p -> "{bcrypt}" + BCRYPT.encode(p));
        jdbc.update("""
            insert into users (email, password_hash, full_name, role, status, auth_provider, email_verified_at)
            values (?, ?, ?, ?, 'ACTIVE', 'LOCAL', now())
            """, email.trim().toLowerCase(Locale.ROOT), hash, displayName, role);
    }
}
