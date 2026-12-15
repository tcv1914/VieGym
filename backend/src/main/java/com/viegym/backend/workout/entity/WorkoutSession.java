package com.viegym.backend.workout.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Vòng đời một buổi tập (database.md §6.3, docs/53 D4). Chuyển trạng thái luôn trên dòng đã khóa. */
@Entity
@Table(name = "workout_sessions")
public class WorkoutSession {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "workout_schedule_id", nullable = false, updatable = false)
    private UUID scheduleId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SessionStatus status;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "paused_at")
    private Instant pausedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "discarded_at")
    private Instant discardedAt;

    @Column(name = "discard_reason", length = 500)
    private String discardReason;

    @Column(name = "total_paused_seconds", nullable = false)
    private int totalPausedSeconds;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "planned_snapshot", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<PlannedExercise> plannedSnapshot = new ArrayList<>();

    @Column(name = "start_request_key", length = 100, updatable = false)
    private String startRequestKey;

    @Column(name = "finish_request_key", length = 100)
    private String finishRequestKey;

    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkoutSession() {
    }

    public WorkoutSession(UUID userId, UUID scheduleId, String title, List<PlannedExercise> snapshot,
                          String startRequestKey, Instant now) {
        this.userId = userId;
        this.scheduleId = scheduleId;
        this.title = title;
        this.plannedSnapshot = new ArrayList<>(snapshot);
        this.startRequestKey = startRequestKey;
        this.status = SessionStatus.IN_PROGRESS;
        this.startedAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void pause(Instant now) {
        this.status = SessionStatus.PAUSED;
        this.pausedAt = now;
        this.updatedAt = now;
    }

    /** Backend cộng thời gian pause authoritative. */
    public void resume(Instant now) {
        this.totalPausedSeconds += secondsBetween(pausedAt, now);
        this.pausedAt = null;
        this.status = SessionStatus.IN_PROGRESS;
        this.updatedAt = now;
    }

    /**
     * Thời lượng tập = finishedAt − startedAt − tổng pause; đang pause thì tính tới pausedAt (D5).
     * Gọi trước {@link #finish}.
     */
    public int activeSecondsAt(Instant now) {
        Instant end = status == SessionStatus.PAUSED && pausedAt != null ? pausedAt : now;
        return Math.max(0, secondsBetween(startedAt, end) - totalPausedSeconds);
    }

    public void finish(String requestKey, Instant now) {
        if (status == SessionStatus.PAUSED && pausedAt != null) {
            this.totalPausedSeconds += secondsBetween(pausedAt, now);
            this.pausedAt = null;
        }
        this.status = SessionStatus.COMPLETED;
        this.finishedAt = now;
        this.finishRequestKey = requestKey;
        this.updatedAt = now;
    }

    public void discard(String reason, Instant now) {
        if (status == SessionStatus.PAUSED && pausedAt != null) {
            this.totalPausedSeconds += secondsBetween(pausedAt, now);
            this.pausedAt = null;
        }
        this.status = SessionStatus.DISCARDED;
        this.discardedAt = now;
        this.discardReason = reason;
        this.updatedAt = now;
    }

    private static int secondsBetween(Instant from, Instant to) {
        return (int) Math.max(0, Duration.between(from, to).getSeconds());
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public String getTitle() {
        return title;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getPausedAt() {
        return pausedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public Instant getDiscardedAt() {
        return discardedAt;
    }

    public int getTotalPausedSeconds() {
        return totalPausedSeconds;
    }

    public List<PlannedExercise> getPlannedSnapshot() {
        return plannedSnapshot;
    }

    public String getFinishRequestKey() {
        return finishRequestKey;
    }

    public int getVersion() {
        return version;
    }
}
