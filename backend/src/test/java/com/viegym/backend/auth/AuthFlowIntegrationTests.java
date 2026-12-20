package com.viegym.backend.auth;

import com.viegym.backend.TestAccounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Các tình huống AUTH-xx trong plan/huong-dan-ngay-4.md §9, chạy trên PostgreSQL thật (Testcontainers). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthFlowIntegrationTests {
    private static final String PASSWORD = "Matkhau123";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtEncoder jwtEncoder;

    // AUTH-03
    @Test
    void invalidRegisterReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"khong-phai-email","password":"ngan","displayName":" "}
                """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='email')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field=='password')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field=='displayName')]").exists());
    }

    // AUTH-05, AUTH-09
    @Test
    void loginReturnsTokensAndMeReturnsOnlyOwner() throws Exception {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        register(emailA);
        register(emailB);
        String accessA = JsonPath.read(login(emailA.toUpperCase()), "$.data.accessToken");
        String accessB = JsonPath.read(login(emailB), "$.data.accessToken");

        me(accessA).andExpect(status().isOk()).andExpect(jsonPath("$.data.email").value(emailA));
        me(accessB).andExpect(status().isOk()).andExpect(jsonPath("$.data.email").value(emailB));
    }

    @Test
    void loginResponseIsNotCached() throws Exception {
        String email = uniqueEmail();
        register(email);
        loginRequest(email, PASSWORD)
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
            .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andExpect(jsonPath("$.data.audience").value("MOBILE_USER"))
            .andExpect(jsonPath("$.data.user.displayName").value("Test"))
            .andExpect(jsonPath("$.data.user.status").value("ACTIVE"))
            .andExpect(jsonPath("$.data.user.authProvider").value("LOCAL"))
            .andExpect(jsonPath("$.data.user.onboarding.healthProfileCompleted").value(false))
            .andExpect(jsonPath("$.data.user.onboarding.equipmentCompleted").value(false))
            .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());
    }

    // AUTH-06
    @Test
    void wrongPasswordAndUnknownEmailGiveSameError() throws Exception {
        String email = uniqueEmail();
        register(email);
        loginRequest(email, "SaiMatkhau999")
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
            .andExpect(jsonPath("$.data.accessToken").doesNotExist());
        loginRequest(uniqueEmail(), PASSWORD)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    // BR-A09 (ngày 17, BUG-01): 5 lần sai/email → 429 + Retry-After, kể cả khi lần sau đúng mật khẩu.
    // Email không tồn tại cũng bị chặn y hệt, nên giới hạn không giúp dò tài khoản.
    @Test
    void repeatedWrongPasswordsAreRateLimitedPerEmail() throws Exception {
        String email = uniqueEmail();
        String unknown = uniqueEmail();
        register(email);
        for (int i = 0; i < 5; i++) {
            loginRequest(email, "SaiMatkhau999").andExpect(status().isUnauthorized());
            loginRequest(unknown, "SaiMatkhau999").andExpect(status().isUnauthorized());
        }
        for (String target : new String[] {email, unknown}) {
            loginRequest(target, PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        }
        // Tài khoản khác vẫn đăng nhập được; đúng mật khẩu sau 4 lần sai xóa bộ đếm.
        String other = uniqueEmail();
        register(other);
        for (int i = 0; i < 4; i++) {
            loginRequest(other, "SaiMatkhau999").andExpect(status().isUnauthorized());
        }
        login(other);
        for (int i = 0; i < 4; i++) {
            loginRequest(other, "SaiMatkhau999").andExpect(status().isUnauthorized());
        }
        login(other);
    }

    // Public endpoint không bị chặn vì app gửi kèm access token cũ/hỏng.
    @Test
    void staleBearerHeaderDoesNotBlockLogin() throws Exception {
        String email = uniqueEmail();
        register(email);
        mvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, "Bearer rac")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk());
    }

    // AUTH-07
    @Test
    void meWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    // AUTH-08
    @Test
    void forgedExpiredOrForeignTokensAreRejected() throws Exception {
        String email = uniqueEmail();
        register(email);
        String body = login(email);
        UUID userId = UUID.fromString(JsonPath.read(body, "$.data.user.id"));
        String access = JsonPath.read(body, "$.data.accessToken");
        String sid = com.nimbusds.jwt.SignedJWT.parse(access).getJWTClaimsSet().getStringClaim("sid");
        Instant now = Instant.now();

        me("khong-phai-jwt").andExpect(status().isUnauthorized());
        // Chữ ký bằng khóa khác.
        RSAKey otherKey = new RSAKeyGenerator(2048).generate();
        JwtEncoder foreign = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(otherKey)));
        me(sign(foreign, claims(userId, sid, now).build())).andExpect(status().isUnauthorized());
        // Đúng khóa nhưng sai issuer / audience / đã hết hạn / sid lạ.
        me(sign(jwtEncoder, claims(userId, sid, now).issuer("ke-gia-mao").build())).andExpect(status().isUnauthorized());
        // Ký đúng nhưng đổi kênh: phiên trong DB là MOBILE_USER nên aud ADMIN_WEB bị từ chối.
        me(sign(jwtEncoder, claims(userId, sid, now).audience(List.of("ADMIN_WEB")).build()))
            .andExpect(status().isUnauthorized());
        me(sign(jwtEncoder, claims(userId, sid, now).audience(List.of("MOBILE_USER", "ADMIN_WEB")).build()))
            .andExpect(status().isUnauthorized());
        me(sign(jwtEncoder, claims(userId, sid, now).audience(List.of("app-khac")).build()))
            .andExpect(status().isUnauthorized());
        me(sign(jwtEncoder, claims(userId, sid, now.minus(1, ChronoUnit.HOURS)).build()))
            .andExpect(status().isUnauthorized());
        me(sign(jwtEncoder, claims(userId, UUID.randomUUID().toString(), now).build()))
            .andExpect(status().isUnauthorized());
        // Đối chứng: cùng cách ký với claims đúng thì được chấp nhận.
        me(sign(jwtEncoder, claims(userId, sid, now).build())).andExpect(status().isOk());
    }

    // AUTH-10
    @Test
    void userCannotCallAdminApi() throws Exception {
        String email = uniqueEmail();
        register(email);
        String access = JsonPath.read(login(email), "$.data.accessToken");
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // AUTH-11, AUTH-12 (+ BR-A04 v2: dùng lại token cũ sau ân hạn chỉ thu hồi token family = phiên đó)
    @Test
    void refreshRotatesAndReuseRevokesSessions() throws Exception {
        String email = uniqueEmail();
        register(email);
        String otherDevice = login(email);
        String first = login(email);
        String oldRefresh = JsonPath.read(first, "$.data.refreshToken");

        String second = refreshRequest(oldRefresh).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String newRefresh = JsonPath.read(second, "$.data.refreshToken");
        String newAccess = JsonPath.read(second, "$.data.accessToken");
        assertThat(newRefresh).isNotEqualTo(oldRefresh);
        assertThat(jdbc.queryForObject("""
            select old.status || '/' || old.audience || '/' || (old.replaced_by_token_id = nw.id)
            from refresh_tokens old join refresh_tokens nw on nw.session_id = old.session_id and nw.id <> old.id
            where old.consumed_at is not null and nw.consumed_at is null
              and old.session_id in (select s.id from auth_sessions s join users u on u.id = s.user_id
                                     where u.email = ?)""", String.class, email))
            .isEqualTo("REVOKED/MOBILE_USER/true");
        me(newAccess).andExpect(status().isOk());

        // Quá 10 giây ân hạn rồi mới gửi lại token cũ → coi là dùng lại.
        passReuseGrace();
        refreshRequest(oldRefresh).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        refreshRequest(newRefresh).andExpect(status().isUnauthorized());
        me(newAccess).andExpect(status().isUnauthorized());
        // Thiết bị khác (phiên khác) của cùng user không bị ảnh hưởng.
        me(JsonPath.read(otherDevice, "$.data.accessToken")).andExpect(status().isOk());
        refreshRequest(JsonPath.read(otherDevice, "$.data.refreshToken")).andExpect(status().isOk());
    }

    /** Gửi lại token vừa xoay trong ân hạn (2 request refresh gần như cùng lúc): được token mới, phiên còn. */
    @Test
    void reuseWithinGraceKeepsSession() throws Exception {
        String email = uniqueEmail();
        register(email);
        String oldRefresh = JsonPath.read(login(email), "$.data.refreshToken");
        String second = refreshRequest(oldRefresh).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String third = refreshRequest(oldRefresh).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        // Cả hai token kế nhiệm đều dùng được (không biết response nào tới client sau cùng).
        me(JsonPath.read(second, "$.data.accessToken")).andExpect(status().isOk());
        me(JsonPath.read(third, "$.data.accessToken")).andExpect(status().isOk());
        refreshRequest(JsonPath.read(second, "$.data.refreshToken")).andExpect(status().isOk());
        refreshRequest(JsonPath.read(third, "$.data.refreshToken")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from audit_logs a join users u on u.id = a.actor_id "
            + "where a.action = 'REFRESH_TOKEN_REUSE' and u.email = ?", Integer.class, email)).isZero();
    }

    /**
     * Ân hạn chỉ cho token cũ MỘT lượt cấp lại: gửi lại lần thứ hai (lần dùng thứ ba của token) dù còn trong
     * 10 giây → coi là dùng lại, thu hồi family (phiên), ghi audit REFRESH_TOKEN_REUSE.
     */
    @Test
    void secondReuseWithinGraceRevokesFamily() throws Exception {
        String email = uniqueEmail();
        register(email);
        String oldRefresh = JsonPath.read(login(email), "$.data.refreshToken");
        String second = refreshRequest(oldRefresh).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String third = refreshRequest(oldRefresh).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        refreshRequest(oldRefresh).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        assertThat(jdbc.queryForObject("select count(*) from audit_logs a join users u on u.id = a.actor_id "
            + "where a.action = 'REFRESH_TOKEN_REUSE' and u.email = ?", Integer.class, email)).isEqualTo(1);
        // Cả family bị thu hồi: hai token kế nhiệm và access token của chúng hết hiệu lực.
        me(JsonPath.read(second, "$.data.accessToken")).andExpect(status().isUnauthorized());
        me(JsonPath.read(third, "$.data.accessToken")).andExpect(status().isUnauthorized());
        refreshRequest(JsonPath.read(second, "$.data.refreshToken")).andExpect(status().isUnauthorized());
        refreshRequest(JsonPath.read(third, "$.data.refreshToken")).andExpect(status().isUnauthorized());
    }

    /** Đưa mốc xoay của mọi refresh token đã dùng ra ngoài khoảng ân hạn 10 giây (thay cho việc chờ thật). */
    private void passReuseGrace() {
        jdbc.update("update refresh_tokens set consumed_at = consumed_at - interval '1 minute' "
            + "where consumed_at is not null");
    }

    // AUTH-13
    @Test
    void concurrentRefreshWithSameTokenSucceedsWithinGrace() throws Exception {
        String email = uniqueEmail();
        register(email);
        String refresh = JsonPath.read(login(email), "$.data.refreshToken");

        // Ân hạn đủ cho 2 request song song (mỗi token một lượt cấp lại); lần thứ ba bị coi là dùng lại.
        int threads = 2;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            Callable<Integer> call = () -> {
                start.await();
                return refreshRequest(refresh).andReturn().getResponse().getStatus();
            };
            List<Future<Integer>> results = java.util.stream.IntStream.range(0, threads)
                .mapToObj(i -> pool.submit(call)).toList();
            start.countDown();
            long ok = 0;
            for (Future<Integer> result : results) {
                int code = result.get();
                assertThat(code).isIn(200, 401);
                if (code == 200) {
                    ok++;
                }
            }
            // Trong ân hạn 10 giây: request chờ khóa dòng token rồi vẫn được cấp token mới, không ai bị đăng xuất.
            assertThat(ok).isEqualTo(threads);
        } finally {
            pool.shutdownNow();
        }
    }

    // AUTH-14
    @Test
    void logoutRevokesOnlyCurrentSession() throws Exception {
        String email = uniqueEmail();
        register(email);
        String phone = login(email);
        String tablet = login(email);
        String refresh = JsonPath.read(phone, "$.data.refreshToken");
        String access = JsonPath.read(phone, "$.data.accessToken");

        logoutRequest(refresh).andExpect(status().isOk());
        refreshRequest(refresh).andExpect(status().isUnauthorized());
        me(access).andExpect(status().isUnauthorized());
        // Idempotent.
        logoutRequest(refresh).andExpect(status().isOk());
        logoutRequest("token-khong-ton-tai").andExpect(status().isOk());
        // Phiên khác của cùng tài khoản vẫn dùng được.
        me(JsonPath.read(tablet, "$.data.accessToken")).andExpect(status().isOk());
        refreshRequest(JsonPath.read(tablet, "$.data.refreshToken")).andExpect(status().isOk());
    }

    // AUTH-15
    @Test
    void lockedAccountIsBlockedEverywhere() throws Exception {
        String email = uniqueEmail();
        register(email);
        String body = login(email);
        jdbc.update("update users set status = 'LOCKED' where email = ?", email);

        me(JsonPath.read(body, "$.data.accessToken")).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        refreshRequest(JsonPath.read(body, "$.data.refreshToken")).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        loginRequest(email, PASSWORD).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        // Sai mật khẩu vẫn chỉ thấy lỗi chung, không lộ trạng thái khóa.
        loginRequest(email, "SaiMatkhau999").andExpect(status().isUnauthorized());
    }

    private static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private void register(String email) throws Exception {
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
    }

    private String login(String email) throws Exception {
        return loginRequest(email, PASSWORD).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private ResultActions loginRequest(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private ResultActions refreshRequest(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
            .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private ResultActions logoutRequest(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
            .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private ResultActions me(String accessToken) throws Exception {
        return mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private static JwtClaimsSet.Builder claims(UUID userId, String sid, Instant issuedAt) {
        return JwtClaimsSet.builder()
            .issuer("viegym-backend")
            .audience(List.of("MOBILE_USER"))
            .subject(userId.toString())
            .claim("sid", sid)
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plus(15, ChronoUnit.MINUTES));
    }

    private static String sign(JwtEncoder encoder, JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
