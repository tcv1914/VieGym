package com.viegym.backend.common;

import com.viegym.backend.TestAccounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** API_specs.md §1.4–§1.8: envelope thành công, body lỗi, correlation id, phân trang. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiContractIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final String CORRELATION = "X-Correlation-Id";

    @Autowired
    MockMvc mvc;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void successIsWrappedInEnvelope() throws Exception {
        mvc.perform(get("/api/v1/system/health")).andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.message").value("OK"))
            .andExpect(jsonPath("$.data").exists())
            .andExpect(header().exists(CORRELATION));
    }

    @Test
    void createdKeepsStatusAndIsWrapped() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerJson(newEmail())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data").exists());
    }

    @Test
    void noContentHasEmptyBody() throws Exception {
        String token = login(newEmail());
        String date = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).minusDays(1).toString();
        mvc.perform(put("/api/v1/weight-logs/" + date).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"weightKg\":65}"))
            .andExpect(status().isCreated());
        MvcResult result = mvc.perform(delete("/api/v1/weight-logs/" + date)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isNoContent()).andReturn();
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }

    @Test
    void pagePayloadUsesContentAndTotalElements() throws Exception {
        String token = login(newEmail());
        mvc.perform(get("/api/v1/exercises").param("page", "0").param("size", "2")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.content").isArray())
            .andExpect(jsonPath("$.data.page").value(0))
            .andExpect(jsonPath("$.data.size").value(2))
            .andExpect(jsonPath("$.data.totalElements").isNumber())
            .andExpect(jsonPath("$.data.totalPages").isNumber())
            .andExpect(jsonPath("$.data.hasNext").isBoolean())
            .andExpect(jsonPath("$.data.items").doesNotExist())
            .andExpect(jsonPath("$.items").doesNotExist());
    }

    @Test
    void pageSizeOverHundredIsRejected() throws Exception {
        String token = login(newEmail());
        mvc.perform(get("/api/v1/exercises").param("size", "101")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='size')]").isNotEmpty());
    }

    @Test
    void validationErrorHasFieldIssuesAndGeneratedCorrelationId() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\",\"password\":\"\",\"displayName\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.message").isString())
            .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.timestamp").isString())
            .andExpect(jsonPath("$.fieldErrors").doesNotExist())
            .andExpect(jsonPath("$.errors[?(@.field=='email')]").isNotEmpty())
            .andReturn();
        String body = result.getResponse().getContentAsString();
        List<Map<String, String>> errors = JsonPath.read(body, "$.errors");
        assertThat(errors).isNotEmpty().allSatisfy(e -> {
            assertThat(e.get("field")).isNotBlank();
            assertThat(e.get("code")).matches("[A-Z_]+");
            assertThat(e.get("message")).isNotBlank();
        });
        String header = result.getResponse().getHeader(CORRELATION);
        assertThat(UUID.fromString(header)).isNotNull();
        assertThat((String) JsonPath.read(body, "$.correlationId")).isEqualTo(header);
    }

    @Test
    void givenCorrelationIdIsEchoedInHeaderAndErrorBody() throws Exception {
        mvc.perform(post("/api/v1/auth/register").header(CORRELATION, "client-req-123")
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(header().string(CORRELATION, "client-req-123"))
            .andExpect(jsonPath("$.correlationId").value("client-req-123"));
        mvc.perform(get("/api/v1/system/health").header(CORRELATION, "ok-id"))
            .andExpect(header().string(CORRELATION, "ok-id"));
    }

    @Test
    void unsafeOrTooLongCorrelationIdIsReplaced() throws Exception {
        String tooLong = "a".repeat(101);
        String replaced = mvc.perform(get("/api/v1/system/health").header(CORRELATION, tooLong))
            .andReturn().getResponse().getHeader(CORRELATION);
        assertThat(replaced).isNotEqualTo(tooLong);
        assertThat(UUID.fromString(replaced)).isNotNull();
        String unsafe = mvc.perform(get("/api/v1/system/health").header(CORRELATION, "bad id\t<script>"))
            .andReturn().getResponse().getHeader(CORRELATION);
        assertThat(UUID.fromString(unsafe)).isNotNull();
    }

    @Test
    void unauthenticatedUsesErrorShape() throws Exception {
        mvc.perform(get("/api/v1/weight-logs").header(CORRELATION, "sec-1"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(CORRELATION, "sec-1"))
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
            .andExpect(jsonPath("$.message").isString())
            .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.errors").isEmpty())
            .andExpect(jsonPath("$.correlationId").value("sec-1"))
            .andExpect(jsonPath("$.timestamp").isString());
    }

    @Test
    void forbiddenUsesErrorShape() throws Exception {
        String token = login(newEmail());
        mvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("FORBIDDEN"))
            .andExpect(jsonPath("$.correlationId").isString());
    }

    @Test
    void notFoundErrorDetailsGoIntoData() throws Exception {
        String token = login(newEmail());
        mvc.perform(delete("/api/v1/weight-logs/2001-01-01")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
    }

    private static String newEmail() {
        return "c" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static String registerJson(String email) {
        return "{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Test\"}".formatted(email, PASSWORD);
    }

    private String login(String email) throws Exception {
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }
}
