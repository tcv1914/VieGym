package com.viegym.backend.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import com.viegym.backend.common.exception.ApiException;

/**
 * CSRF cho phiên Admin web dùng cookie (docs/51 D5): mỗi lần cấp/xoay refresh token sinh một CSRF secret mới,
 * trả cho client trong JSON, chỉ lưu SHA-256 ở {@code refresh_tokens.csrf_secret_hash}. Giá trị hợp lệ là
 * secret của refresh token CÒN HIỆU LỰC mới nhất của phiên (secret cũ hết hiệu lực khi refresh).
 */
@Service
public class AdminCsrfService {
    private final JdbcTemplate jdbc;
    private final TokenService tokenService;

    public AdminCsrfService(JdbcTemplate jdbc, TokenService tokenService) {
        this.jdbc = jdbc;
        this.tokenService = tokenService;
    }

    /** Secret ngẫu nhiên 256 bit, chỉ trả cho client. */
    String newSecret() {
        return tokenService.newRefreshToken();
    }

    static String hash(String secret) {
        return TokenService.sha256Hex("csrf:" + secret);
    }

    /** So hash trong thời gian hằng; header thiếu/không có secret hiện hành → false. */
    public boolean matches(UUID sessionId, String headerValue) {
        if (headerValue == null || headerValue.isBlank() || headerValue.length() > 200) {
            return false;
        }
        List<String> current = jdbc.queryForList("""
            select csrf_secret_hash from refresh_tokens
            where session_id = ? and status = 'ACTIVE' and consumed_at is null and revoked_at is null
              and csrf_secret_hash is not null
            order by created_at desc limit 1
            """, String.class, sessionId);
        if (current.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(current.get(0).getBytes(StandardCharsets.US_ASCII),
            hash(headerValue).getBytes(StandardCharsets.US_ASCII));
    }

    public static ApiException invalid() {
        return new ApiException(HttpStatus.FORBIDDEN, "CSRF_INVALID", "Yêu cầu không hợp lệ, vui lòng tải lại trang");
    }
}
