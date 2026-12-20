package com.viegym.backend.dataset;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Danh mục equipment / muscle_groups: mã đã được V24 seed. Insert-only (docs/49 §11): không ghi đè tên đã có,
 * chỉ báo cáo chênh lệch; mã lạ làm hỏng cả lô (đổi danh mục phải đi qua migration).
 */
final class CatalogDatasetWriter {
    private final JdbcTemplate jdbc;

    CatalogDatasetWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void write(String table, List<JsonNode> items, ImportReport report) {
        Map<String, Map<String, Object>> existing = new HashMap<>();
        boolean hasRegion = table.equals("muscle_groups");
        String regionColumn = hasRegion ? ", region" : "";
        for (Map<String, Object> row : jdbc.queryForList(
            "select code, name, name_en" + regionColumn + " from " + table)) {
            existing.put((String) row.get("code"), row);
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode item : items) {
            String code = null;
            try {
                code = Fields.reqStr(item, "code", 50);
                if (!existing.containsKey(code)) {
                    throw new DatasetImportException("Mã " + table + " chưa có trong danh mục DB: " + code);
                }
                if (!seen.add(code)) {
                    throw new Fields.Rejected("mã trùng trong file");
                }
                String nameVi = Fields.reqStr(item, "nameVi", 100);
                String nameEn = Fields.reqStr(item, "nameEn", 100);
                Map<String, Object> row = existing.get(code);
                if (hasRegion) {
                    String region = Fields.optStr(item, "region", 12);
                    if (region != null && !region.equals(row.get("region"))) {
                        report.note("regionMismatch:" + code, region + " (DB: " + row.get("region") + ")");
                    }
                }
                if (nameVi.equals(row.get("name")) && nameEn.equals(row.get("name_en"))) {
                    report.unchanged++;
                    continue;
                }
                // Insert-only: giữ tên hiện có, chỉ ghi nhận để review.
                report.note("nameDiffers:" + code, nameVi + " / " + nameEn + " (DB: " + row.get("name") + " / " + row.get("name_en") + ")");
                report.unchanged++;
            } catch (Fields.Rejected ex) {
                report.reject(code, ex.getMessage());
            }
        }
        List<String> missing = existing.keySet().stream().filter(c -> !seen.contains(c)).sorted().toList();
        if (!missing.isEmpty()) {
            report.noteList("missingFromExport", missing);
        }
    }
}
