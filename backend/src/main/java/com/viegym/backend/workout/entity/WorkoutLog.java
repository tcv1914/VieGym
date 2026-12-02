package com.viegym.backend.workout.entity;

import com.viegym.backend.exercise.entity.Exercise;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Kết quả thực tế của một buổi đã xếp lịch hoặc tập tự do (docs/03 §5, docs/42). Mọi tên đều là
 * snapshot lúc ghi: sửa giáo án, đổi tên hay ẩn bài sau này không đổi log (WO-BR04). Từ v1.1 người
 * dùng sửa/xóa được log của mình, có khóa lạc quan bằng {@code revision}.
 */
@Entity
@Table(name = "workout_logs")
public class WorkoutLog {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "schedule_id", updatable = false)
    private UUID scheduleId;

    @Column(name = "workout_date", nullable = false, updatable = false)
    private LocalDate workoutDate;

    @Column(name = "workout_name_snapshot", nullable = false, length = 100)
    private String workoutName;

    /** Null với tập tự do. */
    @Column(name = "program_name_snapshot", updatable = false, length = 100)
    private String programName;

    /** Chỉ có ở tập tự do (chống gửi lặp); log theo lịch dùng UNIQUE (schedule_id). */
    @Column(name = "client_request_id", updatable = false)
    private UUID clientRequestId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(length = 1000)
    private String note;

    @Column(nullable = false)
    private int revision;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // orphanRemoval: sửa log thay toàn bộ bài/hiệp (docs/42 F2).
    @OneToMany(mappedBy = "log", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderNo")
    private List<WorkoutLogExercise> exercises = new ArrayList<>();

    protected WorkoutLog() {
    }

    public WorkoutLog(UUID userId, UUID scheduleId, UUID clientRequestId, LocalDate workoutDate, String workoutName,
                      String programName, Instant startedAt, Instant endedAt, String note, Instant now) {
        this.userId = userId;
        this.scheduleId = scheduleId;
        this.clientRequestId = clientRequestId;
        this.workoutDate = workoutDate;
        this.workoutName = workoutName;
        this.programName = programName;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.note = note;
        this.revision = 1;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public WorkoutLogExercise addExercise(Exercise exercise, int orderNo, Instant now) {
        return addExercise(exercise.getId(), exercise.getName(), orderNo, now);
    }

    /** {@code exerciseName} là snapshot: khi sửa log, bài đã có giữ tên đã chụp lúc ghi. */
    public WorkoutLogExercise addExercise(UUID exerciseId, String exerciseName, int orderNo, Instant now) {
        WorkoutLogExercise item = new WorkoutLogExercise(this, exerciseId, exerciseName, orderNo, now);
        exercises.add(item);
        return item;
    }

    /** Sửa log (docs/42 F2): người gọi đã xóa bài cũ, thêm bài mới; ngày tập không đổi. */
    public void edit(String workoutName, Instant startedAt, Instant endedAt, String note, Instant now) {
        this.workoutName = workoutName;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.note = note;
        this.revision++;
        this.updatedAt = now;
    }

    public boolean isFree() {
        return scheduleId == null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public LocalDate getWorkoutDate() {
        return workoutDate;
    }

    public String getWorkoutName() {
        return workoutName;
    }

    public String getProgramName() {
        return programName;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public int getRevision() {
        return revision;
    }

    public UUID getClientRequestId() {
        return clientRequestId;
    }

    public List<WorkoutLogExercise> getExercises() {
        return exercises;
    }
}
