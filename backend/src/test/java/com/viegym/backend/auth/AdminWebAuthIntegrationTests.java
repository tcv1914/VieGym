package com.viegym.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Gói 3B (docs/51): phiên Admin web bằng cookie + CSRF, audit_logs có redact, GET /admin/audit-logs. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminWebAuthIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String LOGIN = "/api/v1/admin/auth/login";
    private static final String REFRESH = "/api/v1/admin/auth/refresh";
    private static final String LOGOUT = "/api/v1/admin/auth/logout";
    private static final String SESSION = "/api/v1/admin/auth/session";
    private static final String FOODS = "/api/v1/admin/foods";
    private static final String AUDIT = "/api/v1/admin/audit-logs";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    // IP riêng cho mỗi lớp test: giới hạn đăng nhập sai theo IP không lẫn với test khác.
    private final String ip = "10.%d.%d.%d".formatted(ThreadLocalRandom.current().nextInt(1, 250),
        ThreadLocalRandom.current().nextInt(1, 250), ThreadLocalRandom.current().nextInt(1, 250));

    @AfterEach
    void removeCreatedFoods() {
        jdbc.update("delete from foods where code like 'ADM-%'");
    }

    // ---------- Đăng nhập ----------

    @Test
    void loginSetsHardenedCookiesAndReturnsNoTokens() throws Exception {
        Admin admin = newAdmin();
        MockHttpServletResponse res = perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", admin.email, "password", PASSWORD))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.admin.id").value(admin.id.toString()))
            .andExpect(jsonPath("$.data.admin.email").value(admin.email))
            .andExpect(jsonPath("$.data.admin.role").value("ADMIN"))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andExpect(jsonPath("$.data.csrfToken").isString())
            .andExpect(jsonPath("$.data.accessToken").doesNotExist())
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
            .andReturn().getResponse();

        String access = setCookie(res, AdminWebCookies.ACCESS);
        String refresh = setCookie(res, AdminWebCookies.REFRESH);
        assertThat(access).contains("Path=/api/v1/admin;").contains("Max-Age=900").contains("HttpOnly")
            .contains("Secure").contains("SameSite=Strict");
        assertThat(refresh).contains("Path=/api/v1/admin/auth;").contains("HttpOnly").contains("Secure")
            .contains("SameSite=Strict");
        assertThat(maxAge(refresh)).isBetween(30L * 86400 - 60, 30L * 86400);
        String body = res.getContentAsString();
        assertThat(body).doesNotContain(value(access)).doesNotContain(value(refresh));
        // csrf chỉ lưu dạng hash.
        String csrf = JsonPath.read(body, "$.data.csrfToken");
        assertThat(count("select count(*) from refresh_tokens where csrf_secret_hash = ?", csrf)).isZero();

        Cookie at = new Cookie(AdminWebCookies.ACCESS, value(access));
        String session = perform(get(SESSION).cookie(at))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.admin.email").value(admin.email))
            .andExpect(jsonPath("$.data.admin.role").value("ADMIN"))
            .andExpect(jsonPath("$.data.expiresAt").isString())
            .andExpect(jsonPath("$.data.csrfToken").doesNotExist())
            .andReturn().getResponse().getContentAsString();
        assertThat(session).doesNotContain(value(access)).doesNotContain("password");

        assertThat(jdbc.queryForList("select action || ':' || result || ':' || actor_id from audit_logs "
            + "where target_type = 'USER' and target_id = ?", String.class, admin.id))
            .containsExactly("ADMIN_LOGIN:SUCCEEDED:" + admin.id);
    }

    @Test
    void userWrongPasswordAndUnknownEmailAllGetInvalidCredentials() throws Exception {
        String userEmail = uniqueEmail("u");
        TestAccounts.signUp(jdbc, userEmail, PASSWORD, "User");
        Admin admin = newAdmin();
        for (Map<String, String> creds : List.of(
            Map.of("email", userEmail, "password", PASSWORD),
            Map.of("email", admin.email, "password", "SaiMatKhau1"),
            Map.of("email", uniqueEmail("ghost"), "password", PASSWORD))) {
            MockHttpServletResponse res = perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                    .content(json(creds)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn().getResponse();
            assertThat(res.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        }
        UUID userId = jdbc.queryForObject("select id from users where email = ?", UUID.class, userEmail);
        assertThat(count("select count(*) from auth_sessions where user_id = ?", userId)).isZero();
        assertThat(jdbc.queryForList("select result || ':' || coalesce(actor_id::text, '-') || ':' "
                + "|| (change_summary->>'reason') from audit_logs where action = 'ADMIN_LOGIN' and target_id = ?",
            String.class, userId)).containsExactly("DENIED:-:NOT_ACTIVE_ADMIN");
        assertThat(jdbc.queryForList("select change_summary->>'reason' from audit_logs where action = 'ADMIN_LOGIN' "
            + "and target_id = ?", String.class, admin.id)).containsExactly("BAD_CREDENTIALS");
    }

    // ---------- CSRF ----------

    @Test
    void cookieMutationRequiresMatchingCsrfHeader() throws Exception {
        Session s = login(newAdmin());
        perform(get(FOODS).cookie(s.accessCookie())).andExpect(status().isOk());

        perform(post(FOODS).cookie(s.accessCookie()).contentType(MediaType.APPLICATION_JSON).content(json(food("Không CSRF"))))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        perform(post(FOODS).cookie(s.accessCookie()).header(AdminWebCookies.CSRF_HEADER, s.csrf + "x")
                .contentType(MediaType.APPLICATION_JSON).content(json(food("Sai CSRF"))))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(count("select count(*) from foods where code like 'ADM-%'")).isZero();

        perform(post(FOODS).cookie(s.accessCookie()).header(AdminWebCookies.CSRF_HEADER, s.csrf)
                .contentType(MediaType.APPLICATION_JSON).content(json(food("Đúng CSRF"))))
            .andExpect(status().isCreated());
    }

    // ---------- Refresh ----------

    @Test
    void refreshRotatesCookiesAndCsrfAndReuseRevokes() throws Exception {
        Admin admin = newAdmin();
        Session first = login(admin);

        // Không nhận refresh token qua JSON.
        perform(post(REFRESH).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("refreshToken", first.refresh))))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        MockHttpServletResponse res = perform(post(REFRESH).cookie(first.refreshCookie()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.admin.email").value(admin.email))
            .andExpect(jsonPath("$.data.expiresIn").value(900))
            .andExpect(jsonPath("$.data.accessToken").doesNotExist())
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist())
            .andReturn().getResponse();
        Session second = session(res);
        assertThat(second.refresh).isNotEqualTo(first.refresh);
        assertThat(second.csrf).isNotEqualTo(first.csrf);
        assertThat(setCookie(res, AdminWebCookies.REFRESH)).contains("HttpOnly").contains("SameSite=Strict");

        // CSRF cũ hết hiệu lực sau khi xoay.
        perform(post(FOODS).cookie(second.accessCookie()).header(AdminWebCookies.CSRF_HEADER, first.csrf)
                .contentType(MediaType.APPLICATION_JSON).content(json(food("CSRF cũ"))))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        perform(post(FOODS).cookie(second.accessCookie()).header(AdminWebCookies.CSRF_HEADER, second.csrf)
                .contentType(MediaType.APPLICATION_JSON).content(json(food("CSRF mới"))))
            .andExpect(status().isCreated());

        // Dùng lại refresh cũ (quá 10 giây ân hạn) → 401, xóa cookie, thu hồi cả phiên.
        jdbc.update("update refresh_tokens set consumed_at = consumed_at - interval '1 minute' "
            + "where consumed_at is not null");
        MockHttpServletResponse reuse = perform(post(REFRESH).cookie(first.refreshCookie()))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"))
            .andReturn().getResponse();
        assertThat(maxAge(setCookie(reuse, AdminWebCookies.ACCESS))).isZero();
        assertThat(maxAge(setCookie(reuse, AdminWebCookies.REFRESH))).isZero();
        perform(post(REFRESH).cookie(second.refreshCookie())).andExpect(status().isUnauthorized());
        perform(get(SESSION).cookie(second.accessCookie())).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForList("select result || ':' || actor_id || ':' || (change_summary->>'audience') "
            + "from audit_logs where action = 'REFRESH_TOKEN_REUSE' and actor_id = ?", String.class, admin.id))
            .containsExactly("DENIED:" + admin.id + ":ADMIN_WEB");
    }

    // ---------- Logout ----------

    @Test
    void logoutNeedsCsrfRevokesAndClearsCookies() throws Exception {
        Admin admin = newAdmin();
        Session s = login(admin);
        perform(post(LOGOUT).cookie(s.accessCookie(), s.refreshCookie()))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        perform(get(SESSION).cookie(s.accessCookie())).andExpect(status().isOk());

        MockHttpServletResponse res = perform(post(LOGOUT).cookie(s.accessCookie(), s.refreshCookie())
                .header(AdminWebCookies.CSRF_HEADER, s.csrf))
            .andExpect(status().isOk()).andReturn().getResponse();
        assertCleared(res);
        perform(get(SESSION).cookie(s.accessCookie())).andExpect(status().isUnauthorized());
        perform(post(REFRESH).cookie(s.refreshCookie())).andExpect(status().isUnauthorized());
        assertThat(count("select count(*) from audit_logs where action = 'ADMIN_LOGOUT' and actor_id = ?", admin.id))
            .isEqualTo(1);

        // Không có cookie → vẫn 200 và xóa cookie.
        assertCleared(perform(post(LOGOUT)).andExpect(status().isOk()).andReturn().getResponse());
    }

    @Test
    void logoutClearsCookiesEvenWhenSessionExpired() throws Exception {
        Admin admin = newAdmin();
        Session s = login(admin);
        jdbc.update("update auth_sessions set expires_at = now() - interval '1 minute' where user_id = ?", admin.id);
        perform(get(SESSION).cookie(s.accessCookie())).andExpect(status().isUnauthorized());
        // Access cookie hết hạn/không hợp lệ cũng không chặn đăng xuất.
        assertCleared(perform(post(LOGOUT).cookie(s.accessCookie(), s.refreshCookie()))
            .andExpect(status().isOk()).andReturn().getResponse());
        assertCleared(perform(post(LOGOUT).cookie(new Cookie(AdminWebCookies.ACCESS, "rac"), s.refreshCookie())
                .header(AdminWebCookies.CSRF_HEADER, s.csrf))
            .andExpect(status().isOk()).andReturn().getResponse());
    }

    // ---------- Kênh (audience) ----------

    @Test
    void mobileTokensAreRejectedOnAdminAndAdminCookieOnMobile() throws Exception {
        String userEmail = uniqueEmail("m");
        TestAccounts.signUp(jdbc, userEmail, PASSWORD, "Mobile");
        String mobile = JsonPath.read(perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", userEmail, "password", PASSWORD))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.data.accessToken");

        perform(get(FOODS).header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        perform(get(FOODS).cookie(new Cookie(AdminWebCookies.ACCESS, mobile))).andExpect(status().isForbidden());
        perform(get(SESSION).header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile)).andExpect(status().isForbidden());
        // Tài khoản được nâng lên ADMIN nhưng vẫn cầm phiên MOBILE_USER: sai kênh, cả Bearer lẫn cookie.
        jdbc.update("update users set role = 'ADMIN' where email = ?", userEmail);
        perform(get(FOODS).header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"));
        perform(get(FOODS).cookie(new Cookie(AdminWebCookies.ACCESS, mobile)))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"));
        perform(post(FOODS).header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile)
                .contentType(MediaType.APPLICATION_JSON).content(json(food("Sai kênh"))))
            .andExpect(status().isForbidden());
        assertThat(count("select count(*) from foods where code like 'ADM-%'")).isZero();

        Session admin = login(newAdmin());
        // API mobile không đọc cookie admin: như chưa đăng nhập.
        perform(get("/api/v1/users/me").cookie(admin.accessCookie())).andExpect(status().isUnauthorized());
        perform(post("/api/v1/auth/password/change").cookie(admin.accessCookie())
                .header(AdminWebCookies.CSRF_HEADER, admin.csrf).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "Matkhau999"))))
            .andExpect(status().isUnauthorized());
        // Access token admin gửi dạng Bearer ở API mobile → sai kênh.
        perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.access))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"));
    }

    // ---------- Audit ----------

    @Test
    void foodCreationIsAuditedWithRedactedSummaryAndCorrelationId() throws Exception {
        Admin admin = newAdmin();
        Session s = login(admin);
        String correlation = "corr-3b-" + UUID.randomUUID();
        String foodId = JsonPath.read(perform(post(FOODS).cookie(s.accessCookie())
                .header(AdminWebCookies.CSRF_HEADER, s.csrf).header("X-Correlation-Id", correlation)
                .header(HttpHeaders.USER_AGENT, "AdminWebTest/1.0")
                .contentType(MediaType.APPLICATION_JSON).content(json(food("Phở audit"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");

        Map<String, Object> row = jdbc.queryForMap("""
            select actor_id, actor_role, action, target_type, target_id, result, change_summary::text as summary,
                   correlation_id, host(ip_address) as ip, user_agent
            from audit_logs where target_id = ?::uuid""", foodId);
        assertThat(row.get("actor_id")).isEqualTo(admin.id);
        assertThat(row).containsEntry("actor_role", "ADMIN").containsEntry("action", "CREATE")
            .containsEntry("target_type", "FOOD").containsEntry("result", "SUCCEEDED")
            .containsEntry("correlation_id", correlation).containsEntry("ip", ip)
            .containsEntry("user_agent", "AdminWebTest/1.0");
        String summary = (String) row.get("summary");
        assertThat((String) JsonPath.read(summary, "$.after.name")).isEqualTo("Phở audit");
        assertThat(summary).doesNotContain(s.csrf).doesNotContain(s.access).doesNotContainIgnoringCase("password");

        // Đổi mật khẩu của USER: actor = chính user, không lưu mật khẩu.
        String userEmail = uniqueEmail("pw");
        TestAccounts.signUp(jdbc, userEmail, PASSWORD, "PW");
        String mobile = JsonPath.read(perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", userEmail, "password", PASSWORD))))
            .andReturn().getResponse().getContentAsString(), "$.data.accessToken");
        perform(post("/api/v1/auth/password/change").header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "Matkhau999"))))
            .andExpect(status().isOk());
        UUID userId = jdbc.queryForObject("select id from users where email = ?", UUID.class, userEmail);
        assertThat(jdbc.queryForList("select action || ':' || result || ':' || actor_role || ':' || "
            + "coalesce(change_summary::text, '-') from audit_logs where actor_id = ?", String.class, userId))
            .containsExactly("PASSWORD_CHANGE:SUCCEEDED:USER:-");
    }

    @Test
    void auditLogsEndpointFiltersPagesAndHidesSecrets() throws Exception {
        Admin admin = newAdmin();
        Session s = login(admin);
        String correlation = "corr-list-" + UUID.randomUUID();
        String foodId = JsonPath.read(perform(post(FOODS).cookie(s.accessCookie())
                .header(AdminWebCookies.CSRF_HEADER, s.csrf).header("X-Correlation-Id", correlation)
                .contentType(MediaType.APPLICATION_JSON).content(json(food("Bún audit"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");
        // Một lần đăng nhập sai để có bản ghi DENIED.
        perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("email", admin.email, "password", "SaiMatKhau1")))).andExpect(status().isUnauthorized());

        String byCorrelation = perform(get(AUDIT).cookie(s.accessCookie()).param("correlationId", correlation))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].action").value("CREATE"))
            .andExpect(jsonPath("$.data.content[0].targetType").value("FOOD"))
            .andExpect(jsonPath("$.data.content[0].targetId").value(foodId))
            .andExpect(jsonPath("$.data.content[0].actorId").value(admin.id.toString()))
            .andExpect(jsonPath("$.data.content[0].actorEmail").value(admin.email))
            .andExpect(jsonPath("$.data.content[0].result").value("SUCCEEDED"))
            .andExpect(jsonPath("$.data.content[0].changeSummary.after.name").value("Bún audit"))
            .andReturn().getResponse().getContentAsString();
        assertThat(byCorrelation).doesNotContain(s.csrf).doesNotContain(s.access).doesNotContain(s.refresh);

        perform(get(AUDIT).cookie(s.accessCookie()).param("targetType", "FOOD").param("targetId", foodId))
            .andExpect(jsonPath("$.data.totalElements").value(1));
        perform(get(AUDIT).cookie(s.accessCookie()).param("actorId", admin.id.toString()).param("action", "CREATE"))
            .andExpect(jsonPath("$.data.totalElements").value(1));
        perform(get(AUDIT).cookie(s.accessCookie()).param("action", "ADMIN_LOGIN").param("result", "DENIED")
                .param("targetId", admin.id.toString()))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].actorId").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].changeSummary.reason").value("BAD_CREDENTIALS"));
        // Mới nhất trước: lần đăng nhập sai sau lần tạo món.
        perform(get(AUDIT).cookie(s.accessCookie()).param("targetId", admin.id.toString()))
            .andExpect(jsonPath("$.data.content[0].result").value("DENIED"))
            .andExpect(jsonPath("$.data.content[1].result").value("SUCCEEDED"));
        String future = Instant.now().plusSeconds(3600).toString();
        perform(get(AUDIT).cookie(s.accessCookie()).param("correlationId", correlation).param("from", future))
            .andExpect(jsonPath("$.data.totalElements").value(0));
        perform(get(AUDIT).cookie(s.accessCookie()).param("correlationId", correlation)
                .param("from", Instant.now().minusSeconds(3600).toString()).param("to", future))
            .andExpect(jsonPath("$.data.totalElements").value(1));
        perform(get(AUDIT).cookie(s.accessCookie()).param("size", "101"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        perform(get(AUDIT).cookie(s.accessCookie()).param("result", "MAYBE"))
            .andExpect(status().isBadRequest());

        // USER không đọc được audit.
        String userEmail = uniqueEmail("ua");
        TestAccounts.signUp(jdbc, userEmail, PASSWORD, "U");
        String mobile = JsonPath.read(perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", userEmail, "password", PASSWORD))))
            .andReturn().getResponse().getContentAsString(), "$.data.accessToken");
        perform(get(AUDIT).header(HttpHeaders.AUTHORIZATION, "Bearer " + mobile)).andExpect(status().isForbidden());
        perform(get(AUDIT)).andExpect(status().isUnauthorized());
    }

    // ---------- Hỗ trợ ----------

    private record Admin(String email, UUID id) {
    }

    private record Session(String access, String refresh, String csrf) {
        Cookie accessCookie() {
            return new Cookie(AdminWebCookies.ACCESS, access);
        }

        Cookie refreshCookie() {
            return new Cookie(AdminWebCookies.REFRESH, refresh);
        }
    }

    private Admin newAdmin() {
        String email = uniqueEmail("adm");
        TestAccounts.createAdmin(jdbc, email, PASSWORD, "Admin");
        return new Admin(email, jdbc.queryForObject("select id from users where email = ?", UUID.class, email));
    }

    private Session login(Admin admin) throws Exception {
        return session(perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", admin.email, "password", PASSWORD))))
            .andExpect(status().isOk()).andReturn().getResponse());
    }

    private static Session session(MockHttpServletResponse res) throws Exception {
        return new Session(value(setCookie(res, AdminWebCookies.ACCESS)), value(setCookie(res, AdminWebCookies.REFRESH)),
            JsonPath.read(res.getContentAsString(), "$.data.csrfToken"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }));
    }

    private static void assertCleared(MockHttpServletResponse res) {
        for (String name : List.of(AdminWebCookies.ACCESS, AdminWebCookies.REFRESH)) {
            String cookie = setCookie(res, name);
            assertThat(value(cookie)).isEmpty();
            assertThat(maxAge(cookie)).isZero();
            assertThat(cookie).contains("HttpOnly").contains("Secure").contains("SameSite=Strict");
        }
        assertThat(setCookie(res, AdminWebCookies.ACCESS)).contains("Path=/api/v1/admin;");
        assertThat(setCookie(res, AdminWebCookies.REFRESH)).contains("Path=/api/v1/admin/auth;");
    }

    private static String setCookie(MockHttpServletResponse res, String name) {
        return res.getHeaders(HttpHeaders.SET_COOKIE).stream().filter(h -> h.startsWith(name + "="))
            .reduce((a, b) -> b).orElseThrow(() -> new AssertionError("Thiếu Set-Cookie " + name));
    }

    private static String value(String setCookie) {
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    private static long maxAge(String setCookie) {
        for (String part : setCookie.split(";")) {
            if (part.strip().startsWith("Max-Age=")) {
                return Long.parseLong(part.strip().substring("Max-Age=".length()));
            }
        }
        throw new AssertionError("Thiếu Max-Age: " + setCookie);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private static String uniqueEmail(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static String json(Object body) {
        return JSON.writeValueAsString(body);
    }

    private static Map<String, Object> food(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("category", "Bánh đa, bún, phở");
        body.put("servingAmount", 1);
        body.put("servingUnit", "phần");
        body.put("gramsPerServing", 420);
        body.put("caloriesPerServing", new BigDecimal("500"));
        body.put("proteinGPerServing", new BigDecimal("20"));
        body.put("carbsGPerServing", new BigDecimal("60"));
        body.put("fatGPerServing", new BigDecimal("15"));
        body.put("estimated", true);
        body.put("visibility", "HIDDEN");
        return body;
    }
}
