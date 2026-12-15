package com.viegym.backend.workout.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Một buổi được xếp vào ngày cụ thể (database.md §6.2). {@code title} là snapshot tên buổi; buổi nguồn có thể
 * về null khi bị xóa khỏi giáo án sau khi lịch đã kết thúc.
 */
@Entity
@Table(name = "workout_schedules")
public class WorkoutSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "workout_program_id")
    private UUID workoutProgramId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workout_day_id")
    private WorkoutDay workoutDay;

    @Column(name = "scheduled_date", nullable = false)
    private LocalDate scheduledDate;

    @Column(name = "scheduled_time")
    private LocalTime scheduledTime;

    @Column(nullable = false, length = 160)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScheduleStatus status;

    @Column(length = 500)
    private String note;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkoutSchedule() {
    }

    public WorkoutSchedule(UUID userId, UUID workoutProgramId, WorkoutDay workoutDay, LocalDate scheduledDate,
                           LocalTime scheduledTime, String title, String note, Instant now) {
        this.userId = userId;
        this.workoutProgramId = workoutProgramId;
        this.workoutDay = workoutDay;
        this.scheduledDate = scheduledDate;
        this.scheduledTime = scheduledTime;
        this.title = title;
        this.note = note;
        this.status = ScheduleStatus.PLANNED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void reschedule(LocalDate date, LocalTime time, String title, String note, Instant now) {
        this.scheduledDate = date;
        this.scheduledTime = time;
        this.title = title;
        this.note = note;
        this.updatedAt = now;
    }

    public void cancel(String reason, Instant now) {
        this.status = ScheduleStatus.CANCELLED;
        this.cancelReason = reason;
        this.updatedAt = now;
    }

    public void complete(Instant now) {
        this.status = ScheduleStatus.COMPLETED;
        this.completedAt = now;
        this.updatedAt = now;
    }

    public void miss(Instant now) {
        this.status = ScheduleStatus.MISSED;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getWorkoutProgramId() {
        return workoutProgramId;
    }

    public WorkoutDay getWorkoutDay() {
        return workoutDay;
    }

    public LocalDate getScheduledDate() {
        return scheduledDate;
    }

    public LocalTime getScheduledTime() {
        return scheduledTime;
    }

    public String getTitle() {
        return title;
    }

    public ScheduleStatus getStatus() {
        return status;
    }

    public String getNote() {
        return note;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
