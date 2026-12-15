package com.viegym.backend.workout.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Giáo án của user ({@code userId} khác null) hoặc giáo án mẫu ({@code userId} null).
 * {@link #days} có thể chứa buổi archived của dữ liệu cũ (V32); nơi hiển thị dùng {@link #currentDays()}.
 */
@Entity
@Table(name = "workout_programs")
public class WorkoutProgram {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "program_type", nullable = false, length = 30)
    private ProgramType programType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProgramStatus status;

    @Column(name = "is_template", nullable = false, updatable = false)
    private boolean template;

    @Column(name = "source_template_id", updatable = false)
    private UUID sourceTemplateId;

    /** Hibernate tự tăng khi giáo án đổi; service so với version client gửi để báo 409. */
    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @OneToMany(mappedBy = "program", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dayNumber")
    private List<WorkoutDay> days = new ArrayList<>();

    protected WorkoutProgram() {
    }

    /** Giáo án cá nhân; giáo án mẫu chỉ vào bằng migration seed. */
    public WorkoutProgram(UUID userId, String name, ProgramType programType, String description,
                          UUID sourceTemplateId, Instant now) {
        this.userId = userId;
        this.name = name;
        this.programType = programType;
        this.description = description;
        this.status = ProgramStatus.INACTIVE;
        this.template = false;
        this.sourceTemplateId = sourceTemplateId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public WorkoutDay addDay(String name, int dayNumber, String note, Instant now) {
        WorkoutDay day = new WorkoutDay(this, name, dayNumber, note, now);
        days.add(day);
        return day;
    }

    public void removeDay(WorkoutDay day) {
        days.remove(day);
    }

    /** Sắp theo dayNumber: @OrderBy chỉ áp khi nạp. */
    public List<WorkoutDay> currentDays() {
        return days.stream().filter(d -> !d.isArchived())
            .sorted(Comparator.comparingInt(WorkoutDay::getDayNumber)).toList();
    }

    public void update(String name, ProgramType programType, String description, Instant now) {
        this.name = name;
        this.programType = programType;
        this.description = description;
        this.updatedAt = now;
    }

    public void setStatus(ProgramStatus status, Instant now) {
        if (this.status != status) {
            this.status = status;
            this.updatedAt = now;
        }
    }

    /** Tăng version kể cả khi chỉ con (buổi/bài) đổi. */
    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public void archive(Instant now) {
        this.deletedAt = now;
        this.status = ProgramStatus.ARCHIVED;
        this.updatedAt = now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isActive() {
        return status == ProgramStatus.ACTIVE && !template;
    }

    public boolean isOwnedBy(UUID userId) {
        return !template && this.userId.equals(userId);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public ProgramType getProgramType() {
        return programType;
    }

    public ProgramStatus getStatus() {
        return status;
    }

    public boolean isTemplate() {
        return template;
    }

    public UUID getSourceTemplateId() {
        return sourceTemplateId;
    }

    public int getVersion() {
        return version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<WorkoutDay> getDays() {
        return days;
    }
}
