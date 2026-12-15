package com.viegym.backend.exercise.repository;

import com.viegym.backend.exercise.entity.Exercise;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ExerciseRepository extends JpaRepository<Exercise, UUID>, JpaSpecificationExecutor<Exercise> {
    Optional<Exercise> findByIdAndActiveTrue(UUID id);

    /** Admin sửa: khóa dòng để so revision rồi ghi không bị chen giữa (docs/31 §3). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Exercise e where e.id = :id")
    Optional<Exercise> findForUpdate(UUID id);

    /** Admin kiểm tra trùng tên ở ứng dụng (V25 bỏ UNIQUE tên); bài đã xóa mềm không tính. */
    @Query("select count(e) > 0 from Exercise e where lower(e.name) = lower(:name) and e.deletedAt is null")
    boolean existsLiveByName(String name);

    @Query("select count(e) > 0 from Exercise e where lower(e.name) = lower(:name) and e.deletedAt is null "
        + "and e.id <> :id")
    boolean existsLiveByNameAndIdNot(String name, UUID id);

    /** UNIQUE slug tính cả bài đã xóa mềm. */
    boolean existsBySlug(String slug);

    boolean existsBySlugAndIdNot(String slug, UUID id);
}
