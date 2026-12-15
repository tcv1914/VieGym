package com.viegym.backend.dataset;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Số liệu và báo cáo của một lô; lưu vào dataset_import_batches.report (jsonb). */
public final class ImportReport {
    /** Tránh report phình to khi cả nghìn bản ghi cùng một lý do. */
    static final int MAX_LISTED = 200;

    int total;
    int inserted;
    /** Bản ghi seed cũ được nhận lại (giữ UUID) ở lần nhập đầu. */
    int adopted;
    /** Import key đã có trong registry: bỏ qua, không ghi đè (insert-only). */
    int skipped;
    int hidden;
    /** Chỉ dùng cho danh mục equipment/muscle_groups: số dòng đổi tên. */
    int updated;
    int unchanged;
    private final List<Map<String, String>> rejected = new ArrayList<>();
    private int rejectedCount;
    private final Map<String, Object> notes = new LinkedHashMap<>();

    void reject(String importKey, String reason) {
        rejectedCount++;
        if (rejected.size() < MAX_LISTED) {
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("importKey", importKey == null ? "" : importKey);
            entry.put("reason", reason);
            rejected.add(entry);
        }
    }

    void note(String key, Object value) {
        notes.put(key, value);
    }

    /** Danh sách có giới hạn kèm tổng số (vd. bản ghi nguồn khác không còn trong export). */
    void noteList(String key, List<String> values) {
        notes.put(key + "Count", values.size());
        notes.put(key, values.size() > MAX_LISTED ? values.subList(0, MAX_LISTED) : values);
    }

    public int total() {
        return total;
    }

    public int adopted() {
        return adopted;
    }

    public int inserted() {
        return inserted;
    }

    public int updated() {
        return updated;
    }

    public int skipped() {
        return skipped;
    }

    public int hidden() {
        return hidden;
    }

    public int unchanged() {
        return unchanged;
    }

    public int rejectedCount() {
        return rejectedCount;
    }

    Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updated", updated);
        out.put("unchanged", unchanged);
        out.put("rejectedCount", rejectedCount);
        out.put("rejected", rejected);
        out.putAll(notes);
        return out;
    }
}
