package com.viegym.backend.workout.entity;

import com.viegym.backend.exercise.entity.Exercise;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "workout_days")
public class WorkoutDay {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_program_id", nullable = false, updatable = false)
    private WorkoutProgram program;

    @Column(name = "day_number", nullable = false)
    private short dayNumber;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(columnDefinition = "text")
    private String note;

    /** Chỉ dữ liệu cũ (V32): buổi đã gỡ nhưng còn lịch PLANNED. */
    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    private List<WorkoutExercise> exercises = new ArrayList<>();

    protected WorkoutDay() {
    }

    WorkoutDay(WorkoutProgram program, String name, int dayNumber, String note, Instant now) {
        this.program = program;
        this.name = name;
        this.dayNumber = (short) dayNumber;
        this.note = note;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public WorkoutExercise addExercise(Exercise exercise, int sortOrder, ExerciseTarget target, Instant now) {
        WorkoutExercise e = new WorkoutExercise(this, exercise, sortOrder, target, now);
        exercises.add(e);
        return e;
    }

    public void removeExercise(WorkoutExercise exercise) {
        exercises.remove(exercise);
    }

    public void update(String name, int dayNumber, String note, Instant now) {
        this.name = name;
        this.dayNumber = (short) dayNumber;
        this.note = note;
        this.updatedAt = now;
    }

    /** Dời số thứ tự tạm khỏi khoảng thật trước khi đánh lại (UNIQUE không DEFERRABLE). */
    public void moveAside(int offset) {
        this.dayNumber = (short) (dayNumber + offset);
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public List<WorkoutExercise> sortedExercises() {
        return exercises.stream().sorted(Comparator.comparingInt(WorkoutExercise::getSortOrder)).toList();
    }

    public UUID getId() {
        return id;
    }

    public WorkoutProgram getProgram() {
        return program;
    }

    public int getDayNumber() {
        return dayNumber;
    }

    public String getName() {
        return name;
    }

    public String getNote() {
        return note;
    }

    public List<WorkoutExercise> getExercises() {
        return exercises;
    }
}
