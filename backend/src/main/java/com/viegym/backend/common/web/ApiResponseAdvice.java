package com.viegym.backend.common.web;

import com.viegym.backend.common.exception.ApiError;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tools.jackson.databind.ObjectMapper;

/**
 * Bọc mọi body JSON thành công của controller trong {@link ApiEnvelope} (API_specs.md §1.5).
 * Body rỗng (204) giữ nguyên; lỗi ({@link ApiError}) và body đã bọc không bị bọc lần nữa.
 */
@RestControllerAdvice(basePackages = "com.viegym.backend")
public class ApiResponseAdvice implements ResponseBodyAdvice<Object> {
    private final ObjectMapper objectMapper;

    public ApiResponseAdvice(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body == null || body instanceof ApiEnvelope<?> || body instanceof ApiError) {
            return body;
        }
        if (!MediaType.APPLICATION_JSON.isCompatibleWith(selectedContentType)
            && !selectedContentType.getSubtype().endsWith("+json")) {
            return body;
        }
        var envelope = ApiEnvelope.ok(body);
        if (StringHttpMessageConverter.class.isAssignableFrom(selectedConverterType)) {
            return objectMapper.writeValueAsString(envelope);
        }
        return envelope;
    }
}
