package com.viegym.backend.dataset;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Chạy importer rồi thoát (docs/49 §7). Chỉ bật với profile {@code dataset-import}:
 * <pre>
 * cd backend
 * ./mvnw spring-boot:run -Dspring-boot.run.profiles=dataset-import \
 *   -Dspring-boot.run.arguments="--viegym.import.dir=../datasets/exports --viegym.import.datasets=all"
 * </pre>
 * Mã thoát 0 khi mọi dataset SUCCEEDED, 1 khi có dataset FAILED.
 */
@Component
@Profile("dataset-import")
public class DatasetImportRunner implements ApplicationRunner, ExitCodeGenerator {
    private static final Logger log = LoggerFactory.getLogger(DatasetImportRunner.class);

    private final DatasetImportService service;
    private final ConfigurableApplicationContext context;
    private final Path dir;
    private final String datasets;
    private final boolean exit;
    private int exitCode;

    public DatasetImportRunner(DatasetImportService service, ConfigurableApplicationContext context,
                               @Value("${viegym.import.dir:../datasets/exports}") String dir,
                               @Value("${viegym.import.datasets:all}") String datasets,
                               @Value("${viegym.import.exit:true}") boolean exit) {
        this.service = service;
        this.context = context;
        this.dir = Path.of(dir);
        this.datasets = datasets;
        this.exit = exit;
    }

    static List<Dataset> parseDatasets(String value) {
        if (value == null || value.isBlank() || value.strip().equalsIgnoreCase("all")) {
            return List.of(Dataset.values());
        }
        return Arrays.stream(value.split(",")).filter(s -> !s.isBlank()).map(Dataset::parse).toList();
    }

    @Override
    public void run(ApplicationArguments args) {
        List<DatasetImportService.Result> results;
        try {
            log.info("Dataset import từ {} ({})", dir.toAbsolutePath().normalize(), datasets);
            results = service.importDirectory(dir, parseDatasets(datasets));
            exitCode = results.stream().allMatch(DatasetImportService.Result::succeeded) ? 0 : 1;
            for (DatasetImportService.Result r : results) {
                log.info("{} {} batch={} {}", r.dataset(), r.status(), r.batchId(), r.error() == null ? "" : r.error());
            }
        } catch (RuntimeException ex) {
            log.error("Dataset import lỗi: {}", ex.getMessage(), ex);
            exitCode = 1;
        }
        if (exit) {
            System.exit(SpringApplication.exit(context, this));
        }
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    int exitCode() {
        return exitCode;
    }
}
