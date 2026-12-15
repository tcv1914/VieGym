package com.viegym.backend.dataset;

import java.util.Locale;

/** Các dataset nhập được, theo thứ tự chạy (danh mục trước, bài tập/món sau). */
public enum Dataset {
    EQUIPMENT("equipment"),
    MUSCLE_GROUP("muscle_groups"),
    EXERCISE("exercises"),
    FOOD("foods");

    /** Giá trị trường {@code dataset} trong file và phần giữa tên file viegym_&lt;name&gt;_v&lt;n&gt;.json. */
    private final String exportName;

    Dataset(String exportName) {
        this.exportName = exportName;
    }

    public String exportName() {
        return exportName;
    }

    /** Nhận cả tên enum (EXERCISE) lẫn tên trong file (exercises). */
    public static Dataset parse(String value) {
        String v = value.strip();
        for (Dataset d : values()) {
            if (d.name().equalsIgnoreCase(v) || d.exportName.equalsIgnoreCase(v)) {
                return d;
            }
        }
        throw new IllegalArgumentException("Dataset không hỗ trợ: " + value.toLowerCase(Locale.ROOT));
    }
}
