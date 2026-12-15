package com.viegym.backend.workout.repository;

import com.viegym.backend.workout.entity.ScheduleStatus;
import com.viegym.backend.workout.entity.WorkoutSchedule;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WorkoutScheduleRepository extends JpaRepository<WorkoutSchedule, UUID> {
    String RANGE = """
        select s from WorkoutSchedule s left join fetch s.workoutDay d left join fetch d.program
        where s.userId = :userId and s.scheduledDate between :from and :to
        """;
    String ORDER = " order by s.scheduledDate, s.scheduledTime nulls last, s.createdAt, s.id";

    @Query(RANGE + ORDER)
    List<WorkoutSchedule> findInRange(UUID userId, LocalDate from, LocalDate to);

    @Query(RANGE + " and s.status = :status" + ORDER)
    List<WorkoutSchedule> findInRange(UUID userId, LocalDate from, LocalDate to, ScheduleStatus status);

    @Query("select s from WorkoutSchedule s left join fetch s.workoutDay d left join fetch d.program "
        + "where s.id = :id and s.userId = :userId")
    Optional<WorkoutSchedule> findOwned(UUID id, UUID userId);

    /** SELECT ... FOR UPDATE chỉ trên dòng lịch (không join, để không khóa lan sang giáo án). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WorkoutSchedule s where s.id = :id and s.userId = :userId")
    Optional<WorkoutSchedule> findOwnedForUpdate(UUID id, UUID userId);

    @Query("select s from WorkoutSchedule s where s.workoutProgramId = :programId and s.status = :status")
    List<WorkoutSchedule> findByProgramAndStatus(UUID programId, ScheduleStatus status);

    @Query("select count(s) > 0 from WorkoutSchedule s where s.workoutDay.id in :dayIds and s.status = :status")
    boolean existsByDaysAndStatus(Collection<UUID> dayIds, ScheduleStatus status);

    /** Lịch terminal giữ snapshot title; FK buổi về null trước khi xóa buổi (API_specs §4). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update WorkoutSchedule s set s.workoutDay = null, s.updatedAt = :now where s.workoutDay.id in :dayIds")
    int detachDays(Collection<UUID> dayIds, Instant now);

    long countByUserIdAndScheduledDateAndStatusNot(UUID userId, LocalDate date, ScheduleStatus status);
}
