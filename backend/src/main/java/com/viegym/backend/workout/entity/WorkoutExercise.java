package com.viegym.backend.workout.entity;

import com.viegym.backend.exercise.entity.Exercise;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Bài dự kiến trong buổi: số liệu kế hoạch, không phải kết quả tập. */
@Entity
@Table(name = "workout_exercises")
public class WorkoutExercise {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_day_id", nullable = false, updatable = false)
    private WorkoutDay day;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false)
    private Exercise exercise;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    @Column(name = "target_sets", nullable = false)
    private short targetSets;

    @Column(name = "target_reps_min")
    private Short targetRepsMin;

    @Column(name = "target_reps_max")
    private Short targetRepsMax;

    @Column(name = "target_duration_seconds")
    private Integer targetDurationSeconds;

    @Column(name = "rest_seconds", nullable = false)
    private int restSeconds;

    /** docs/47 B1: null = chưa đặt, 0 = không dùng tạ ngoài. */
    @Column(name = "target_weight_kg", precision = 5, scale = 2)
    private BigDecimal targetWeightKg;

    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkoutExercise() {
    }

    WorkoutExercise(WorkoutDay day, Exercise exercise, int sortOrder, ExerciseTarget target, Instant now) {
        this.day = day;
        this.createdAt = now;
        update(exercise, sortOrder, target, now);
    }

    public void update(Exercise exercise, int sortOrder, ExerciseTarget target, Instant now) {
        this.exercise = exercise;
        this.sortOrder = (short) sortOrder;
        this.targetSets = (short) target.sets();
        this.targetRepsMin = target.repsMin() == null ? null : target.repsMin().shortValue();
        this.targetRepsMax = target.repsMax() == null ? null : target.repsMax().shortValue();
        this.targetDurationSeconds = target.durationSeconds();
        this.restSeconds = target.restSeconds();
        this.targetWeightKg = target.weightKg();
        this.note = target.note();
        this.updatedAt = now;
    }

    public void moveAside(int offset) {
        this.sortOrder = (short) (sortOrder + offset);
    }

    public ExerciseTarget target() {
        return new ExerciseTarget(targetSets, getTargetRepsMin(), getTargetRepsMax(), targetDurationSeconds,
            restSeconds, targetWeightKg, note);
    }

    public UUID getId() {
        return id;
    }

    public WorkoutDay getDay() {
        return day;
    }

    public Exercise getExercise() {
        return exercise;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public int getTargetSets() {
        return targetSets;
    }

    public Integer getTargetRepsMin() {
        return targetRepsMin == null ? null : targetRepsMin.intValue();
    }

    public Integer getTargetRepsMax() {
        return targetRepsMax == null ? null : targetRepsMax.intValue();
    }

    public Integer getTargetDurationSeconds() {
        return targetDurationSeconds;
    }

    public int getRestSeconds() {
        return restSeconds;
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public String getNote() {
        return note;
    }
}
