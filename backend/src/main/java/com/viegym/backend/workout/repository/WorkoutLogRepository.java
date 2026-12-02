package com.viegym.backend.workout.repository;

import com.viegym.backend.workout.entity.WorkoutLog;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WorkoutLogRepository extends JpaRepository<WorkoutLog, UUID> {
    Optional<WorkoutLog> findByScheduleId(UUID scheduleId);

    /** Tập tự do gửi lặp (docs/42 F1). */
    Optional<WorkoutLog> findByUserIdAndClientRequestId(UUID userId, UUID clientRequestId);

    /**
     * SELECT ... FOR UPDATE chỉ trên dòng log (không join fetch: PostgreSQL không khóa được phía
     * nullable của outer join). Bài/hiệp tải lười sau đó. Sửa/xóa log (docs/42 F2, F3).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from WorkoutLog l where l.id = :id and l.userId = :userId")
    Optional<WorkoutLog> findOwnedForUpdate(UUID id, UUID userId);

    /** Xóa cứng; bài và hiệp đi theo ON DELETE CASCADE của V8. */
    @Modifying(flushAutomatically = true)
    @Query("delete from WorkoutLog l where l.id = :id")
    int deleteLog(UUID id);

    /** Luôn kèm user: log của người khác trả rỗng như không tồn tại. */
    @Query("select distinct l from WorkoutLog l left join fetch l.exercises where l.id = :id and l.userId = :userId")
    Optional<WorkoutLog> findOwned(UUID id, UUID userId);

    /** Khoảng đóng [from, to] theo {@code workout_date}; thứ tự ổn định cho phân trang. */
    @Query(value = """
        select l from WorkoutLog l where l.userId = :userId and l.workoutDate between :from and :to
        order by l.workoutDate desc, l.createdAt desc, l.id desc
        """, countQuery = """
        select count(l) from WorkoutLog l where l.userId = :userId and l.workoutDate between :from and :to
        """)
    Page<WorkoutLog> findPage(UUID userId, LocalDate from, LocalDate to, Pageable pageable);

    /**
     * Tổng cho một trang trong một truy vấn (không tải từng set của từng log):
     * [logId, số bài, số hiệp, tổng reps, tổng volume tạ ngoài].
     */
    @Query("""
        select e.log.id, count(distinct e.id), count(s.id), coalesce(sum(s.reps), 0),
               coalesce(sum(s.reps * s.weightKg), 0)
        from WorkoutLogExercise e join e.sets s
        where e.log.id in :logIds
        group by e.log.id
        """)
    List<Object[]> totals(Collection<UUID> logIds);

    /** [scheduleId, logId] để lịch biết buổi nào đã có log. */
    @Query("select l.scheduleId, l.id from WorkoutLog l where l.scheduleId in :scheduleIds")
    List<Object[]> logIdsBySchedule(Collection<UUID> scheduleIds);
}
