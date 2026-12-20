package com.viegym.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import com.viegym.backend.auth.otp.OtpMailer;
import com.viegym.backend.auth.otp.OtpPurpose;
import com.viegym.backend.auth.repository.UserRepository;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Gói 3A (docs/51): đăng ký OTP, đăng nhập theo kênh, quên/đổi mật khẩu theo API_specs §2. Email thay bằng
 * {@link OtpMailer} giả để đọc mã.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IdentityIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final String NEW_PASSWORD = "Matkhau456";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SessionService sessionService;

    @Autowired
    UserRepository userRepository;

    @MockitoBean
    OtpMailer mailer;

    // ---------- Đăng ký ----------

    @Test
    void registerThenVerifyActivatesAndReturnsSession() throws Exception {
        String email = uniqueEmail();
        String body = body(mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"displayName":"  Minh An ","email":"  %s ","password":"%s","role":"ADMIN","status":"ACTIVE"}
                    """.formatted(email.toUpperCase(), PASSWORD)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.message").value("Verification instructions have been sent if the address is eligible"))
            .andExpect(jsonPath("$.data.purpose").value("REGISTER"))
            .andExpect(jsonPath("$.data.maskedDestination").value(email.charAt(0) + "***@example.com"))
            .andExpect(jsonPath("$.data.expiresAt").isString())
            .andExpect(jsonPath("$.data.resendAvailableAt").isString())
            .andExpect(jsonPath("$.data.accessToken").doesNotExist())
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist()));
        UUID challenge = UUID.fromString(JsonPath.read(body, "$.data.challengeId"));

        var row = jdbc.queryForMap("select role, status, email_verified_at, full_name, password_hash from users "
            + "where email = ?", email);
        assertThat(row.get("role")).isEqualTo("USER");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("email_verified_at")).isNull();
        assertThat(row.get("full_name")).isEqualTo("Minh An");
        assertThat((String) row.get("password_hash")).startsWith("{bcrypt}").doesNotContain(PASSWORD);
        String code = code(email, OtpPurpose.REGISTER);
        String codeHash = jdbc.queryForObject("select code_hash from otp_codes where id = ?", String.class, challenge);
        assertThat(codeHash).startsWith("{bcrypt}").doesNotContain(code);

        // PENDING: đúng mật khẩu vẫn không có token, kèm challenge để tiếp tục.
        login(email, PASSWORD).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_PENDING"))
            .andExpect(jsonPath("$.data.challenge.challengeId").value(challenge.toString()))
            .andExpect(jsonPath("$.data.accessToken").doesNotExist());
        assertThat(sessionCount(email)).isZero();

        // Không dùng chéo purpose.
        verify(challenge, OtpPurpose.PASSWORD_RESET, code).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OTP_INVALID"));

        String verified = body(verify(challenge, OtpPurpose.REGISTER, code).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.verified").value(true))
            .andExpect(jsonPath("$.data.purpose").value("REGISTER"))
            .andExpect(jsonPath("$.data.resetProof").doesNotExist())
            .andExpect(jsonPath("$.data.session.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.data.session.audience").value("MOBILE_USER"))
            .andExpect(jsonPath("$.data.session.expiresIn").value(900))
            .andExpect(jsonPath("$.data.session.user.email").value(email))
            .andExpect(jsonPath("$.data.session.user.displayName").value("Minh An"))
            .andExpect(jsonPath("$.data.session.user.role").value("USER"))
            .andExpect(jsonPath("$.data.session.user.status").value("ACTIVE"))
            .andExpect(jsonPath("$.data.session.user.authProvider").value("LOCAL"))
            .andExpect(jsonPath("$.data.session.user.onboarding.healthProfileCompleted").value(false))
            .andExpect(jsonPath("$.data.session.user.onboarding.equipmentCompleted").value(false)));
        me(JsonPath.read(verified, "$.data.session.accessToken")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select status from users where email = ?", String.class, email))
            .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select email_verified_at is not null and last_login_at is not null "
            + "from users where email = ?", Boolean.class, email)).isTrue();

        // Mã đã consume.
        verify(challenge, OtpPurpose.REGISTER, code).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        login(email, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void wrongOtpAttemptsAreLimited() throws Exception {
        String email = uniqueEmail();
        UUID challenge = register(email, PASSWORD);
        String code = code(email, OtpPurpose.REGISTER);
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 1; i <= 4; i++) {
            verify(challenge, OtpPurpose.REGISTER, wrong).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        }
        verify(challenge, OtpPurpose.REGISTER, wrong).andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"))
            .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        // Hết lượt thì mã đúng cũng không dùng được.
        verify(challenge, OtpPurpose.REGISTER, code).andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        assertThat(jdbc.queryForObject("select attempt_count from otp_codes where id = ?", Integer.class, challenge))
            .isEqualTo(5);
        assertThat(jdbc.queryForObject("select status from users where email = ?", String.class, email))
            .isEqualTo("PENDING");
    }

    @Test
    void expiredOtpIsRejected() throws Exception {
        String email = uniqueEmail();
        UUID challenge = register(email, PASSWORD);
        String code = code(email, OtpPurpose.REGISTER);
        jdbc.update("update otp_codes set expires_at = now() - interval '1 second' where id = ?", challenge);
        verify(challenge, OtpPurpose.REGISTER, code).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
    }

    @Test
    void resendHasCooldownThenIssuesNewCode() throws Exception {
        String email = uniqueEmail();
        UUID challenge = register(email, PASSWORD);
        String first = code(email, OtpPurpose.REGISTER);

        String retryAfter = mvc.perform(resend(challenge, OtpPurpose.REGISTER))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("OTP_COOLDOWN"))
            .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
            .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        assertThat(Long.parseLong(retryAfter)).isBetween(1L, 61L);
        // Sai purpose / challenge lạ.
        mvc.perform(resend(challenge, OtpPurpose.PASSWORD_RESET)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        mvc.perform(resend(UUID.randomUUID(), OtpPurpose.REGISTER)).andExpect(status().isBadRequest());

        passCooldown(email, challenge);
        mvc.perform(resend(challenge, OtpPurpose.REGISTER)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.challengeId").value(challenge.toString()))
            .andExpect(jsonPath("$.data.purpose").value("REGISTER"));
        String second = codes(email, OtpPurpose.REGISTER, 2).get(1);
        if (!second.equals(first)) {
            verify(challenge, OtpPurpose.REGISTER, first).andExpect(status().isBadRequest());
        }
        verify(challenge, OtpPurpose.REGISTER, second).andExpect(status().isOk());
    }

    /** Email đã ACTIVE: cùng 201 + challenge, không gửi mail, không đổi gì; challenge mồi không verify được. */
    @Test
    void registerExistingActiveEmailDoesNotLeakOrChangeAccount() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "Cu");

        UUID decoy = register(email.toUpperCase(), NEW_PASSWORD);
        org.mockito.Mockito.verify(mailer, after(500).never()).send(eq(email), any(), anyString(), any());
        assertThat(jdbc.queryForObject("select user_id is null from otp_codes where id = ?", Boolean.class, decoy))
            .isTrue();
        for (String guess : List.of("000000", "123456")) {
            verify(decoy, OtpPurpose.REGISTER, guess).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        }
        login(email, PASSWORD).andExpect(status().isOk());
        login(email, NEW_PASSWORD).andExpect(status().isUnauthorized());
    }

    /** Người khác đăng ký lại email đang PENDING không đặt được mật khẩu của mình cho chủ email. */
    @Test
    void reRegisteringPendingEmailCannotHijackPassword() throws Exception {
        String email = uniqueEmail();
        UUID victim = register(email, PASSWORD);
        String victimCode = code(email, OtpPurpose.REGISTER);
        passCooldown(email, null);
        UUID attacker = register(email, NEW_PASSWORD);
        assertThat(attacker).isNotEqualTo(victim);

        verify(victim, OtpPurpose.REGISTER, victimCode).andExpect(status().isOk());
        login(email, NEW_PASSWORD).andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isOk());
        // Challenge còn lại bị vô hiệu khi tài khoản đã kích hoạt.
        String attackerCode = codes(email, OtpPurpose.REGISTER, 2).get(1);
        verify(attacker, OtpPurpose.REGISTER, attackerCode).andExpect(status().isBadRequest());
    }

    // ---------- Chống lách giới hạn bằng request song song ----------

    /** Bắn nhiều lần đăng nhập sai cùng lúc: chỉ tối đa 5 lần được so mật khẩu, còn lại 429. */
    @Test
    void parallelWrongLoginsCannotExceedFailureLimit() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "Song song");
        List<Integer> statuses = parallel(30, () -> login(email, "SaiMatKhau" + UUID.randomUUID())
            .andReturn().getResponse().getStatus());

        assertThat(statuses).containsOnly(401, 429);
        assertThat(statuses.stream().filter(s -> s == 401).count()).isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from security_rate_limit_events where scope = 'LOGIN' "
            + "and subject_key_hash = ? and not succeeded", Integer.class, SecurityRateLimiter.emailKey(email)))
            .isEqualTo(5);
        // Đang bị chặn thì đúng mật khẩu cũng không lọt.
        login(email, PASSWORD).andExpect(status().isTooManyRequests());
    }

    /** Quên mật khẩu bắn song song: cooldown 60 giây vẫn đúng, chỉ gửi đúng một email. */
    @Test
    void parallelForgotPasswordSendsOnlyOneEmail() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "Song song");
        parallel(10, () -> forgot(email).andReturn().getResponse().getStatus());

        org.mockito.Mockito.verify(mailer, after(1000).times(1))
            .send(eq(email), eq(OtpPurpose.PASSWORD_RESET), anyString(), any());
        assertThat(jdbc.queryForObject("select count(*) from security_rate_limit_events where scope = 'OTP_SEND' "
            + "and subject_key_hash = ?", Integer.class, SecurityRateLimiter.emailKey(email))).isEqualTo(1);
    }

    /** Đăng ký cùng email bắn song song: chỉ một challenge thật, một email. */
    @Test
    void parallelRegisterSendsOnlyOneEmail() throws Exception {
        String email = uniqueEmail();
        List<Integer> statuses = parallel(10, () -> mvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Song song\",\"email\":\"%s\",\"password\":\"%s\"}"
                    .formatted(email, PASSWORD)))
            .andReturn().getResponse().getStatus());

        assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
        assertThat(statuses).containsOnly(201, 429);
        org.mockito.Mockito.verify(mailer, after(1000).times(1))
            .send(eq(email), eq(OtpPurpose.REGISTER), anyString(), any());
        assertThat(jdbc.queryForObject("select count(*) from otp_codes where destination = ?", Integer.class, email))
            .isEqualTo(1);
    }

    /** Chạy {@code n} lần {@code call} cùng lúc (cùng xuất phát) và trả kết quả. */
    private static <T> List<T> parallel(int n, java.util.concurrent.Callable<T> call) throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        try {
            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            List<java.util.concurrent.Future<T>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<T> results = new java.util.ArrayList<>();
            for (java.util.concurrent.Future<T> f : futures) {
                results.add(f.get(60, java.util.concurrent.TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- Đăng nhập theo kênh ----------

    @Test
    void adminLoginOnMobileIsRefusedWithoutCreatingSession() throws Exception {
        String email = uniqueEmail();
        TestAccounts.createAdmin(jdbc, email, PASSWORD, "Admin");
        int tokensBefore = jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class);

        login(email, PASSWORD).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ADMIN_WEB_ONLY"))
            .andExpect(jsonPath("$.data.accessToken").doesNotExist())
            .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
        // Sai mật khẩu: lỗi chung, không lộ là tài khoản admin.
        login(email, "SaiMatkhau999").andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(sessionCount(email)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class)).isEqualTo(tokensBefore);
    }

    @Test
    void sessionsAreBoundToTheirChannel() throws Exception {
        // Admin có phiên ADMIN_WEB: gọi được API admin, không gọi được API mobile, không refresh/logout qua /auth.
        String adminEmail = uniqueEmail();
        TestAccounts.createAdmin(jdbc, adminEmail, PASSWORD, "Admin");
        var admin = TestAccounts.adminWebSession(sessionService, userRepository, adminEmail);
        assertThat(jdbc.queryForObject("select audience from refresh_tokens where session_id = ?", String.class,
            admin.sessionId())).isEqualTo("ADMIN_WEB");
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.accessToken()))
            .andExpect(status().isOk());
        me(admin.accessToken()).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"));
        refresh(admin.refreshToken()).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"))
            .andExpect(jsonPath("$.data.accessToken").doesNotExist());
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(admin.refreshToken())))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.accessToken()))
            .andExpect(status().isOk());

        // Token MOBILE_USER không vào được API admin, kể cả khi chủ tài khoản (sau đó) là ADMIN.
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "U");
        String access = JsonPath.read(body(login(email, PASSWORD).andExpect(status().isOk())), "$.data.accessToken");
        jdbc.update("update users set role = 'ADMIN' where email = ?", email);
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("SESSION_AUDIENCE_INVALID"));
    }

    @Test
    void oldPasswordResetPathsAreGone() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "U");
        String access = JsonPath.read(body(login(email, PASSWORD)), "$.data.accessToken");
        for (String path : List.of("/api/v1/auth/forgot-password", "/api/v1/auth/reset-password")) {
            mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"%s\"}".formatted(email)))
                .andExpect(status().is4xxClientError());
        }
    }

    // ---------- Quên / đặt lại / đổi mật khẩu ----------

    @Test
    void forgotVerifyResetWithSingleUseProof() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "U");
        String oldSession = body(login(email, PASSWORD).andExpect(status().isOk()));
        String unknown = uniqueEmail();

        String real = body(forgot("  " + email.toUpperCase() + " ").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.purpose").value("PASSWORD_RESET"))
            .andExpect(jsonPath("$.data.maskedDestination").value(email.charAt(0) + "***@example.com")));
        String fake = body(forgot(unknown).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.purpose").value("PASSWORD_RESET")));
        // Cùng thông điệp, cùng các trường: không phân biệt email có tồn tại.
        assertThat((String) JsonPath.read(real, "$.message")).isEqualTo(JsonPath.read(fake, "$.message"));
        assertThat(JsonPath.<java.util.Map<String, Object>>read(real, "$.data").keySet())
            .isEqualTo(JsonPath.<java.util.Map<String, Object>>read(fake, "$.data").keySet());
        org.mockito.Mockito.verify(mailer, after(300).never()).send(eq(unknown), any(), anyString(), any());
        // Trong cooldown: vẫn 200, không có challenge mới.
        forgot(email).andExpect(status().isOk()).andExpect(jsonPath("$.data").doesNotExist());

        UUID challenge = UUID.fromString(JsonPath.read(real, "$.data.challengeId"));
        String code = code(email, OtpPurpose.PASSWORD_RESET);
        verify(challenge, OtpPurpose.REGISTER, code).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        String verified = body(verify(challenge, OtpPurpose.PASSWORD_RESET, code).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.verified").value(true))
            .andExpect(jsonPath("$.data.session").doesNotExist())
            .andExpect(jsonPath("$.data.resetProof").isString()));
        String proof = JsonPath.read(verified, "$.data.resetProof");
        assertThat(jdbc.queryForObject("select reset_proof_hash from otp_codes where id = ?", String.class, challenge))
            .hasSize(64).isNotEqualTo(proof);

        reset(proof, NEW_PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.data").doesNotExist());
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, NEW_PASSWORD).andExpect(status().isOk());
        me(JsonPath.read(oldSession, "$.data.accessToken")).andExpect(status().isUnauthorized());
        refresh(JsonPath.read(oldSession, "$.data.refreshToken")).andExpect(status().isUnauthorized());
        // Proof chỉ dùng một lần.
        reset(proof, "Matkhau789").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("RESET_PROOF_INVALID"));
        reset("proof-khong-ton-tai", "Matkhau789").andExpect(status().isBadRequest());
        login(email, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void pendingAccountGetsDecoyPasswordReset() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        passCooldown(email, null);
        forgot(email).andExpect(status().isOk()).andExpect(jsonPath("$.data.challengeId").isString());
        org.mockito.Mockito.verify(mailer, after(500).never())
            .send(eq(email), eq(OtpPurpose.PASSWORD_RESET), anyString(), any());
    }

    @Test
    void changePasswordChecksCurrentAndRevokesOtherSessions() throws Exception {
        String email = uniqueEmail();
        TestAccounts.signUp(jdbc, email, PASSWORD, "U");
        String phone = body(login(email, PASSWORD));
        String tablet = body(login(email, PASSWORD));
        String phoneAccess = JsonPath.read(phone, "$.data.accessToken");

        mvc.perform(post("/api/v1/auth/password/change").contentType(MediaType.APPLICATION_JSON)
                .content(changeJson("x", NEW_PASSWORD)))
            .andExpect(status().isUnauthorized());
        change(phoneAccess, "SaiMatkhau999", NEW_PASSWORD).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='currentPassword')]").exists());
        login(email, PASSWORD).andExpect(status().isOk());

        change(phoneAccess, PASSWORD, NEW_PASSWORD).andExpect(status().isOk())
            .andExpect(jsonPath("$.data").doesNotExist());
        me(phoneAccess).andExpect(status().isOk());
        me(JsonPath.read(tablet, "$.data.accessToken")).andExpect(status().isUnauthorized());
        refresh(JsonPath.read(tablet, "$.data.refreshToken")).andExpect(status().isUnauthorized());
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, NEW_PASSWORD).andExpect(status().isOk());

        jdbc.update("update users set auth_provider = 'GOOGLE', provider_subject = ? where email = ?",
            UUID.randomUUID().toString(), email);
        change(phoneAccess, NEW_PASSWORD, "Matkhau789").andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_NOT_SUPPORTED"));
    }

    // ---------- Hỗ trợ ----------

    private static String uniqueEmail() {
        return "i" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private UUID register(String email, String password) throws Exception {
        String body = body(mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Test\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
            .andExpect(status().isCreated()));
        return UUID.fromString(JsonPath.read(body, "$.data.challengeId"));
    }

    private String code(String email, OtpPurpose purpose) {
        return codes(email, purpose, 1).get(0);
    }

    /** Các mã đã gửi tới email (theo thứ tự), chờ đủ {@code count} lần gửi bất đồng bộ. */
    private List<String> codes(String email, OtpPurpose purpose, int count) {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mailer, timeout(5000).times(count))
            .send(eq(email.toLowerCase()), eq(purpose), captor.capture(), eq(Duration.ofMinutes(10)));
        return captor.getAllValues();
    }

    /** Đưa mốc gửi gần nhất ra ngoài cooldown 60 giây (thay cho việc chờ thật). */
    private void passCooldown(String email, UUID challenge) {
        jdbc.update("update security_rate_limit_events set created_at = created_at - interval '2 minutes' "
            + "where scope = 'OTP_SEND' and subject_key_hash = ?", SecurityRateLimiter.emailKey(email));
        if (challenge != null) {
            jdbc.update("update otp_codes set resend_available_at = now() - interval '1 second' where id = ?",
                challenge);
        }
    }

    private int sessionCount(String email) {
        return jdbc.queryForObject("select count(*) from auth_sessions s join users u on u.id = s.user_id "
            + "where u.email = ?", Integer.class, email);
    }

    private ResultActions verify(UUID challenge, OtpPurpose purpose, String code) throws Exception {
        return mvc.perform(post("/api/v1/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
            .content("{\"challengeId\":\"%s\",\"purpose\":\"%s\",\"code\":\"%s\"}".formatted(challenge, purpose, code)));
    }

    private static org.springframework.test.web.servlet.RequestBuilder resend(UUID challenge, OtpPurpose purpose) {
        return post("/api/v1/auth/otp/resend").contentType(MediaType.APPLICATION_JSON)
            .content("{\"challengeId\":\"%s\",\"purpose\":\"%s\"}".formatted(challenge, purpose));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"password\":\"%s\",\"deviceInfo\":\"test\"}".formatted(email, password)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
            .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private ResultActions forgot(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\"}".formatted(email)));
    }

    private ResultActions reset(String proof, String newPassword) throws Exception {
        return mvc.perform(post("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
            .content("{\"resetProof\":\"%s\",\"newPassword\":\"%s\"}".formatted(proof, newPassword)));
    }

    private static String changeJson(String current, String next) {
        return "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next);
    }

    private ResultActions change(String access, String current, String next) throws Exception {
        return mvc.perform(post("/api/v1/auth/password/change").header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
            .contentType(MediaType.APPLICATION_JSON).content(changeJson(current, next)));
    }

    private ResultActions me(String access) throws Exception {
        return mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
