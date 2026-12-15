package com.viegym.backend.workout.repository;

import com.viegym.backend.workout.entity.WorkoutSession;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, UUID> {
    String ACTIVE = "(com.viegym.backend.workout.entity.SessionStatus.IN_PROGRESS, "
        + "com.viegym.backend.workout.entity.SessionStatus.PAUSED)";

    @Query("select w from WorkoutSession w where w.userId = :userId and w.status in " + ACTIVE)
    Optional<WorkoutSession> findActive(UUID userId);

    @Query("select w from WorkoutSession w where w.scheduleId in :scheduleIds and w.status in " + ACTIVE)
    List<WorkoutSession> findActiveBySchedules(Collection<UUID> scheduleIds);

    Optional<WorkoutSession> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WorkoutSession w where w.id = :id and w.userId = :userId")
    Optional<WorkoutSession> findOwnedForUpdate(UUID id, UUID userId);

    Optional<WorkoutSession> findByUserIdAndStartRequestKey(UUID userId, String key);

    Optional<WorkoutSession> findByUserIdAndFinishRequestKey(UUID userId, String key);
}
