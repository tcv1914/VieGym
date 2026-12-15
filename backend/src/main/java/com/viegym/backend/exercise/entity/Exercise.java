package com.viegym.backend.exercise.entity;

import com.viegym.backend.exercise.SearchText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Seed bằng migration (ngày 6); admin tạo/sửa/ẩn từ ngày 14 (docs/31); dataset v2 nhập bằng importer
 * (docs/49 §11). Cột theo database.md §6.1; {@code code}, {@code muscleGroup}, {@code equipment},
 * {@code active}, media là cột cũ giữ tạm cho API hiện tại.
 */
@Entity
@Table(name = "exercises")
public class Exercise {
    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 100)
    private String code;

    @Column(nullable = false, length = 180)
    private String name;

    @Column(name = "search_name", nullable = false, length = 180)
    private String nameSearch;

    @Enumerated(EnumType.STRING)
    @Column(name = "muscle_group", length = 20)
    private MuscleGroup muscleGroup;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Equipment equipment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Difficulty difficulty;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "instruction_steps", nullable = false, columnDefinition = "jsonb")
    private List<String> instructionSteps = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "common_mistakes", nullable = false, columnDefinition = "jsonb")
    private List<String> commonMistakes = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "safety_notes", nullable = false, columnDefinition = "jsonb")
    private List<String> safetyNotes = new ArrayList<>();

    @Column(name = "thumbnail_url", length = 500)
    private String thumbnailUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "media_type", length = 10)
    private MediaType mediaType;

    @Column(name = "media_url", length = 500)
    private String mediaUrl;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "content_source", length = 500)
    private String contentSource;

    @Column(name = "media_license", length = 500)
    private String mediaLicense;

    @Column(nullable = false, length = 200)
    private String slug;

    @Column(name = "name_vi", length = 200)
    private String nameVi;

    @Column(nullable = false, columnDefinition = "text")
    private String description = "";

    @Column(name = "movement_pattern", length = 20)
    private String movementPattern;

    /** PUBLIC/HIDDEN, luôn khớp {@code active}. */
    @Column(nullable = false, length = 20)
    private String visibility = "PUBLIC";

    @Column(nullable = false)
    private int revision;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Exercise() {
    }

    /** Bài admin tạo; {@code code} cố định từ lúc tạo (docs/31 §3), slug lấy theo code. */
    public Exercise(String code, ExerciseValues values, Instant now) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.slug = code;
        this.revision = 1;
        this.updatedAt = now;
        assign(values);
    }

    /** Lịch/giáo án tham chiếu theo id nên thấy nội dung mới; nhật ký tập giữ tên đã ghi. */
    public void update(ExerciseValues values, Instant now) {
        assign(values);
        this.revision++;
        this.updatedAt = now;
    }

    public ExerciseValues values() {
        return new ExerciseValues(name, muscleGroup, equipment, difficulty, getInstructions(), getCommonMistakes(),
            thumbnailUrl, mediaType, mediaUrl, contentSource, mediaLicense, active);
    }

    private void assign(ExerciseValues v) {
        this.name = v.name();
        String searchable = nameVi == null ? v.name() : v.name() + " " + nameVi;
        this.nameSearch = SearchText.fit(SearchText.normalize(searchable), SearchText.MAX_LENGTH);
        this.muscleGroup = v.muscleGroup();
        this.equipment = v.equipment();
        this.difficulty = v.difficulty();
        this.instructionSteps = lines(v.instructions());
        this.commonMistakes = lines(v.commonMistakes());
        this.thumbnailUrl = v.thumbnailUrl();
        this.mediaType = v.mediaType();
        this.mediaUrl = v.mediaUrl();
        this.contentSource = v.contentSource();
        this.mediaLicense = v.mediaLicense();
        this.active = v.active();
        this.visibility = v.active() ? "PUBLIC" : "HIDDEN";
    }

    /** Văn bản "mỗi dòng một ý" của API cũ ↔ mảng JSON trong DB. */
    private static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        if (text != null) {
            for (String line : text.split("\\R")) {
                if (!line.isBlank()) {
                    out.add(line.strip());
                }
            }
        }
        return out;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public MuscleGroup getMuscleGroup() {
        return muscleGroup;
    }

    public Equipment getEquipment() {
        return equipment;
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    /** Các bước nối bằng xuống dòng — giữ nguyên hình dạng API hiện tại. */
    public String getInstructions() {
        return String.join("\n", instructionSteps);
    }

    public String getCommonMistakes() {
        return String.join("\n", commonMistakes);
    }

    public List<String> getInstructionSteps() {
        return List.copyOf(instructionSteps);
    }

    public List<String> getSafetyNotes() {
        return List.copyOf(safetyNotes);
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public MediaType getMediaType() {
        return mediaType;
    }

    public String getMediaUrl() {
        return mediaUrl;
    }

    public boolean isActive() {
        return active;
    }

    public String getContentSource() {
        return contentSource;
    }

    public int getRevision() {
        return revision;
    }

    public String getMediaLicense() {
        return mediaLicense;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getSlug() {
        return slug;
    }

    public String getNameVi() {
        return nameVi;
    }

    public String getDescription() {
        return description;
    }

    public String getMovementPattern() {
        return movementPattern;
    }

    public String getVisibility() {
        return visibility;
    }
}
