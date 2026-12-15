package com.viegym.backend.catalog;

import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.exercise.SearchText;
import java.util.Locale;
import org.springframework.data.domain.Sort;

/** Kiểm tra tham số chung của các endpoint catalog (docs/50 §4): page/size, q, sort. */
public final class CatalogParams {
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_QUERY_LENGTH = 100;

    private CatalogParams() {
    }

    public static void checkPage(int page, int size) {
        if (page < 0) {
            throw ApiException.validation("page", "Số trang phải từ 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.validation("size", "Kích thước trang phải từ 1 đến " + MAX_PAGE_SIZE);
        }
    }

    /**
     * Từ khóa đã chuẩn hóa không dấu. {@code q} ưu tiên hơn {@code keyword} (alias cũ); rỗng sau khi cắt
     * khoảng trắng = không tìm theo tên.
     */
    public static String searchText(String q, String keyword) {
        String raw = q != null && !q.isBlank() ? q : keyword;
        String normalized = SearchText.normalize(raw);
        if (normalized.length() > MAX_QUERY_LENGTH) {
            throw ApiException.validation(q != null && !q.isBlank() ? "q" : "keyword",
                "Từ khóa tối đa " + MAX_QUERY_LENGTH + " ký tự");
        }
        return normalized;
    }

    /** Allowlist chỉ có {@code name}; mặc định (null/rỗng) trả null để nơi gọi tự chọn thứ tự. */
    public static Sort.Direction nameSortDirection(String sort) {
        if (sort == null || sort.isBlank()) {
            return null;
        }
        String[] parts = sort.split(",", -1);
        if (parts.length <= 2 && parts[0].strip().equals("name")) {
            if (parts.length == 1) {
                return Sort.Direction.ASC;
            }
            return switch (parts[1].strip().toLowerCase(Locale.ROOT)) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw badSort();
            };
        }
        throw badSort();
    }

    private static ApiException badSort() {
        return ApiException.validation("sort", "Chỉ hỗ trợ sort=name,asc hoặc name,desc");
    }
}
