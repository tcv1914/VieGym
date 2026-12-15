package com.viegym.backend.dataset;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Nhập export đã xử lý ({@code datasets/exports/viegym_*_v*.json}) vào PostgreSQL (docs/49 §7,
 * VieGym_Dataset.md §14). Mỗi dataset một transaction; lỗi → rollback dataset đó, batch FAILED.
 * Chỉ dùng nội bộ (profile dataset-import, test) — không có endpoint HTTP.
 */
@Service
public class DatasetImportService {
    private static final Logger log = LoggerFactory.getLogger(DatasetImportService.class);
    /** Khóa advisory để hai tiến trình import không chạy chồng nhau. */
    private static final long LOCK_KEY = 0x56474449L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clock clock;

    public DatasetImportService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, Clock clock) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Kết quả một lô, khớp dòng dataset_import_batches. */
    public record Result(UUID batchId, Dataset dataset, String status, ImportReport report, String error) {
        public boolean succeeded() {
            return "SUCCEEDED".equals(status);
        }
    }

    /** Nhập lần lượt các dataset (theo thứ tự enum) từ thư mục; dataset lỗi không chặn dataset sau. */
    public List<Result> importDirectory(Path dir, List<Dataset> datasets) {
        List<Result> results = new ArrayList<>();
        for (Dataset dataset : Dataset.values()) {
            if (datasets.contains(dataset)) {
                results.add(importFile(dataset, findExport(dir, dataset)));
            }
        }
        return results;
    }

    /** File viegym_&lt;dataset&gt;_v&lt;n&gt;.json có n lớn nhất. */
    static Path findExport(Path dir, Dataset dataset) {
        Pattern pattern = Pattern.compile("viegym_" + Pattern.quote(dataset.exportName()) + "_v(\\d+)\\.json");
        Path best = null;
        long bestVersion = -1;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path file : files) {
                Matcher m = pattern.matcher(file.getFileName().toString());
                if (m.matches() && Long.parseLong(m.group(1)) > bestVersion) {
                    bestVersion = Long.parseLong(m.group(1));
                    best = file;
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Không đọc được thư mục export " + dir, ex);
        }
        return best != null ? best : dir.resolve("viegym_" + dataset.exportName() + "_v1.json");
    }

    public Result importFile(Dataset dataset, Path file) {
        byte[] bytes;
        String checksum;
        try {
            bytes = Files.readAllBytes(file);
            checksum = sha256(bytes);
        } catch (IOException ex) {
            return failedWithoutData(dataset, "unknown", "-", "Không đọc được file " + file + ": " + ex.getMessage());
        }
        JsonNode root;
        try {
            root = JSON.readTree(bytes);
        } catch (JacksonException ex) {
            return failedWithoutData(dataset, "unknown", checksum, "JSON không hợp lệ: " + ex.getOriginalMessage());
        }
        String version = root.hasNonNull("version") ? Fields.truncate(root.get("version").asString(), 100) : "unknown";
        UUID batchId = UUID.randomUUID();
        jdbc.update("insert into dataset_import_batches (id, dataset_type, dataset_version, source_checksum, "
            + "started_at, status) values (?, ?, ?, ?, ?, 'RUNNING')", batchId, dataset.name(), version, checksum,
            Timestamp.from(clock.instant()));
        ImportReport report = new ImportReport();
        try {
            tx.executeWithoutResult(status -> {
                jdbc.queryForObject("select pg_advisory_xact_lock(?)::text", String.class, LOCK_KEY);
                List<JsonNode> items = items(root, dataset);
                report.total = items.size();
                // Nhận lại/ẩn seed cũ chỉ ở lần nhập thành công đầu tiên của dataset (docs/49 §11 D9).
                boolean firstImport = jdbc.queryForObject("select not exists (select 1 from dataset_import_batches "
                    + "where dataset_type = ? and status = 'SUCCEEDED')", Boolean.class, dataset.name());
                switch (dataset) {
                    case EQUIPMENT -> new CatalogDatasetWriter(jdbc).write("equipment", items, report);
                    case MUSCLE_GROUP -> new CatalogDatasetWriter(jdbc).write("muscle_groups", items, report);
                    case EXERCISE -> new ExerciseDatasetWriter(jdbc, batchId, firstImport).write(items, report);
                    case FOOD -> new FoodDatasetWriter(jdbc, batchId, firstImport).write(items, report);
                }
                report.note("file", file.getFileName().toString());
                finish(batchId, "SUCCEEDED", report, null);
            });
            log.info("Import {} {}: total={} inserted={} adopted={} skipped={} hidden={} updated={} rejected={}",
                dataset, version, report.total(), report.inserted(), report.adopted(), report.skipped(),
                report.hidden(), report.updated(), report.rejectedCount());
            return new Result(batchId, dataset, "SUCCEEDED", report, null);
        } catch (RuntimeException ex) {
            String error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            log.error("Import {} thất bại, đã rollback: {}", dataset, error);
            ImportReport failed = new ImportReport();
            failed.note("file", file.getFileName().toString());
            finish(batchId, "FAILED", failed, error);
            return new Result(batchId, dataset, "FAILED", failed, error);
        }
    }

    private Result failedWithoutData(Dataset dataset, String version, String checksum, String error) {
        UUID batchId = UUID.randomUUID();
        jdbc.update("insert into dataset_import_batches (id, dataset_type, dataset_version, source_checksum, "
            + "started_at, status) values (?, ?, ?, ?, ?, 'RUNNING')", batchId, dataset.name(), version, checksum,
            Timestamp.from(clock.instant()));
        ImportReport report = new ImportReport();
        finish(batchId, "FAILED", report, error);
        log.error("Import {} thất bại: {}", dataset, error);
        return new Result(batchId, dataset, "FAILED", report, error);
    }

    private static List<JsonNode> items(JsonNode root, Dataset dataset) {
        JsonNode name = root.get("dataset");
        if (name == null || !dataset.exportName().equals(name.asString())) {
            throw new DatasetImportException("Trường dataset của file phải là '" + dataset.exportName() + "'");
        }
        JsonNode items = root.get("items");
        if (items == null || !items.isArray()) {
            throw new DatasetImportException("File thiếu mảng items");
        }
        JsonNode count = root.get("count");
        if (count != null && count.isNumber() && count.asInt() != items.size()) {
            throw new DatasetImportException("count = " + count.asInt() + " nhưng có " + items.size() + " items");
        }
        List<JsonNode> out = new ArrayList<>(items.size());
        for (JsonNode item : items) {
            if (!item.isObject()) {
                throw new DatasetImportException("items chứa phần tử không phải object");
            }
            out.add(item);
        }
        return out;
    }

    private void finish(UUID batchId, String status, ImportReport report, String error) {
        jdbc.update("update dataset_import_batches set status = ?, completed_at = ?, total_records = ?, "
            + "inserted_records = ?, skipped_records = ?, adopted_records = ?, hidden_records = ?, "
            + "rejected_records = ?, error_summary = ?, report = ?::jsonb where id = ?",
            status, Timestamp.from(clock.instant()), report.total(), report.inserted(), report.skipped(),
            report.adopted(), report.hidden(), report.rejectedCount(), error, toJson(report.toMap()), batchId);
    }

    static String toJson(Object value) {
        return JSON.writeValueAsString(value);
    }

    static String sha256(String text) {
        return sha256(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
