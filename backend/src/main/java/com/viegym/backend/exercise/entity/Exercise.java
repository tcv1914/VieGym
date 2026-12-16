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

    @Column(name = "youtube_url", length = 64)
    private String youtubeUrl;

    public String getYoutubeUrl() {
        return youtubeUrl;
    }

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

    @Column(name = "deleted_at", insertable = false)
    private Instant deletedAt;

    @Column(nullable = false)
    private int revision;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Exercise() {
    }

    /** Bài admin tạo; {@code code} cố định từ lúc tạo (docs/31 §3), slug do admin đặt hoặc sinh từ tên. */
    public Exercise(String code, ExerciseValues values, Instant now) {
        this.id = UUID.randomUUID();
        this.code = code;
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

    /** Xóa mềm: ẩn khỏi người dùng nhưng giữ dòng để lịch sử/giáo án còn khóa ngoại (docs/50 §4). */
    public void softDelete(Instant now) {
        this.deletedAt = now;
        this.visibility = "HIDDEN";
        this.active = false;
        this.revision++;
        this.updatedAt = now;
    }

    public ExerciseValues values() {
        return new ExerciseValues(name, nameVi, slug, difficulty, description, List.copyOf(instructionSteps),
            List.copyOf(commonMistakes), List.copyOf(safetyNotes), movementPattern, visibility, muscleGroup,
            equipment, youtubeUrl);
    }

    private void assign(ExerciseValues v) {
        this.name = v.name();
        this.nameVi = v.nameVi();
        String searchable = v.nameVi() == null ? v.name() : v.name() + " " + v.nameVi();
        this.nameSearch = SearchText.fit(SearchText.normalize(searchable), SearchText.MAX_LENGTH);
        this.slug = v.slug();
        this.difficulty = v.difficulty();
        this.description = v.description();
        this.youtubeUrl = v.youtubeUrl();
        this.instructionSteps = new ArrayList<>(v.instructionSteps());
        this.commonMistakes = new ArrayList<>(v.commonMistakes());
        this.safetyNotes = new ArrayList<>(v.safetyNotes());
        this.movementPattern = v.movementPattern();
        this.visibility = v.visibility();
        this.active = "PUBLIC".equals(v.visibility());
        // Cột enum cũ (deprecated) suy từ quan hệ, để code cũ còn đọc đúng.
        this.muscleGroup = v.legacyMuscleGroup();
        this.equipment = v.legacyEquipment();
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

    public List<String> getCommonMistakeSteps() {
        return List.copyOf(commonMistakes);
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

    public boolean isDeleted() {
        return deletedAt != null;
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

    /** Bài còn dùng được ở mọi nơi người dùng thấy: bật, PUBLIC và chưa xóa mềm (docs/50 §4). */
    public boolean isAvailable() {
        return active && "PUBLIC".equals(visibility) && deletedAt == null;
    }
}
