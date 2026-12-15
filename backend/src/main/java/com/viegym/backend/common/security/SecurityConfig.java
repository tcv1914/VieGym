package com.viegym.backend.common.security;

import com.viegym.backend.auth.AdminCsrfService;
import com.viegym.backend.auth.entity.SessionAudience;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {
    private static final String[] PUBLIC_AUTH_ENDPOINTS = {
        "/api/v1/auth/register",
        "/api/v1/auth/otp/verify",
        "/api/v1/auth/otp/resend",
        "/api/v1/auth/login",
        // refresh/logout xác minh refresh token trong body, không cần access token.
        "/api/v1/auth/refresh",
        "/api/v1/auth/logout",
        // Chưa đăng nhập được nên phải public; tự giới hạn tần suất (OTP_SEND).
        "/api/v1/auth/password/forgot",
        "/api/v1/auth/password/reset",
    };

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SessionJwtConverter sessionJwtConverter,
                                    JsonSecurityErrorHandler errorHandler, AdminCsrfService adminCsrf) throws Exception {
        http
            // CSRF mặc định của Spring tắt: mobile chỉ dùng Bearer; admin cookie kiểm bằng AdminCsrfFilter (docs/51 D5).
            .csrf(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/v1/system/health").permitAll()
                // Catalog công khai (docs/50 §4); JWT tùy chọn, có gửi thì vẫn phải hợp lệ. /alternatives cần đăng nhập.
                .requestMatchers(HttpMethod.GET, "/api/v1/exercises", "/api/v1/exercises/{id}",
                    "/api/v1/muscle-groups", "/api/v1/equipment").permitAll()
                // Ảnh/GIF bài tập: Image.network không gửi Bearer; chỉ chứa media công khai.
                .requestMatchers("/media/exercises/**").denyAll()
                .requestMatchers(HttpMethod.GET, "/media/**").permitAll()
                .requestMatchers(HttpMethod.PUT, "/media/upload/{id}").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/media/{id}/access-url").authenticated()
                .requestMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS).permitAll()
                // Admin web auth tự kiểm credential (mật khẩu, cookie refresh + CSRF khi đăng xuất).
                .requestMatchers(HttpMethod.POST, AdminCookieTokenResolver.PUBLIC_ADMIN_AUTH.toArray(String[]::new)).permitAll()
                .requestMatchers("/error").permitAll()
                // Admin API: role ADMIN trong DB VÀ phiên kênh ADMIN_WEB; token MOBILE_USER bị 403.
                .requestMatchers("/api/v1/admin/**", "/api/v1/media/**").access(AuthorizationManagers.allOf(
                    AuthorityAuthorizationManager.hasRole("ADMIN"),
                    AuthorityAuthorizationManager.hasAuthority(SessionAudience.ADMIN_WEB.authority())))
                // Mọi endpoint còn lại (kể cả chưa khai báo) chỉ nhận phiên MOBILE_USER.
                .anyRequest().hasAuthority(SessionAudience.MOBILE_USER.authority()))
            .oauth2ResourceServer(oauth2 -> oauth2
                .bearerTokenResolver(new AdminCookieTokenResolver())
                .jwt(jwt -> jwt.jwtAuthenticationConverter(sessionJwtConverter))
                .authenticationEntryPoint(errorHandler)
                .accessDeniedHandler(errorHandler))
            .addFilterAfter(new AdminCsrfFilter(adminCsrf, errorHandler), BearerTokenAuthenticationFilter.class)
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(errorHandler)
                .accessDeniedHandler(errorHandler));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // Hash có tiền tố {bcrypt}; giữ nguyên để matches chọn đúng encoder.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
