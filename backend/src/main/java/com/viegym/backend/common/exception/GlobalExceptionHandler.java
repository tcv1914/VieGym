package com.viegym.backend.common.exception;

import com.viegym.backend.common.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

/** Mọi lỗi trả body {@link ApiError} (API_specs.md §1.5). */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        // details (vd. workoutLogId, retryAfterSeconds) nằm trong data của body lỗi.
        var body = new ApiError(false, ex.getCode(), ex.getMessage(), ex.getDetails(),
            issues(ex.getFieldErrors()), correlationId(request), Instant.now());
        var response = ResponseEntity.status(ex.getStatus());
        // 429 RATE_LIMITED (docs/05 §12): báo cả qua header chuẩn Retry-After.
        if (ex.getDetails() != null && ex.getDetails().get("retryAfterSeconds") instanceof Number seconds) {
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds.longValue()));
        }
        return response.body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, ApiError.FieldIssue> byField = new LinkedHashMap<>();
        // Mỗi trường một thông báo là đủ cho form trên app.
        ex.getBindingResult().getFieldErrors().forEach(error -> byField.putIfAbsent(error.getField(),
            new ApiError.FieldIssue(error.getField(), upperSnake(error.getCode()), error.getDefaultMessage())));
        return validation(new ArrayList<>(byField.values()), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> handleMalformed(HttpMessageNotReadableException ex, HttpServletRequest request) {
        // JSON đúng cú pháp nhưng một trường sai kiểu (enum lạ, ngày sai định dạng): báo theo trường.
        if (ex.getCause() instanceof MismatchedInputException mismatch) {
            String field = mismatch.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull)
                .reduce((first, second) -> second)
                .orElse(null);
            if (field != null) {
                return validation(List.of(new ApiError.FieldIssue(field, "INVALID_VALUE", "Giá trị không hợp lệ")),
                    request);
            }
        }
        return ResponseEntity.badRequest().body(ApiError.of("MALFORMED_JSON",
            "Nội dung request không đúng định dạng JSON", correlationId(request)));
    }

    /** Query/path sai kiểu: enum lạ, UUID sai định dạng, page không phải số. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return validation(List.of(new ApiError.FieldIssue(ex.getName(), "INVALID_VALUE", "Giá trị không hợp lệ")),
            request);
    }

    /** Query string không giải mã được UTF-8 (vd. %-encode theo bảng mã khác): lỗi của client. */
    @ExceptionHandler(InvalidParameterException.class)
    ResponseEntity<ApiError> handleBadEncoding(HttpServletRequest request) {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR",
            "Tham số không đúng mã hóa UTF-8", correlationId(request)));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> handleNotFound(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ApiError.of("NOT_FOUND", "Không tìm thấy", correlationId(request)));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> handleMethod(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
            .body(ApiError.of("METHOD_NOT_ALLOWED", "Phương thức không được hỗ trợ", correlationId(request)));
    }

    // Không trả stacktrace hay thông điệp nội bộ cho client.
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Lỗi không xử lý tại {}", request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiError.of("INTERNAL_ERROR", "Lỗi hệ thống, vui lòng thử lại sau", correlationId(request)));
    }

    private static ResponseEntity<ApiError> validation(List<ApiError.FieldIssue> issues, HttpServletRequest request) {
        var body = new ApiError(false, "VALIDATION_ERROR", "Dữ liệu không hợp lệ", null, issues,
            correlationId(request), Instant.now());
        return ResponseEntity.badRequest().body(body);
    }

    private static List<ApiError.FieldIssue> issues(Map<String, String> fieldErrors) {
        if (fieldErrors == null) {
            return List.of();
        }
        return fieldErrors.entrySet().stream()
            .map(e -> new ApiError.FieldIssue(e.getKey(), "INVALID", e.getValue())).toList();
    }

    private static String correlationId(HttpServletRequest request) {
        return CorrelationIdFilter.current(request);
    }

    /** "NotBlank" -> "NOT_BLANK", "Positive" -> "POSITIVE". */
    static String upperSnake(String constraint) {
        if (constraint == null || constraint.isBlank()) {
            return "INVALID";
        }
        return constraint.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }
}
