package com.viegym.backend.workout.repository;

import com.viegym.backend.workout.entity.ProgramStatus;
import com.viegym.backend.workout.entity.WorkoutProgram;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WorkoutProgramRepository extends JpaRepository<WorkoutProgram, UUID> {
    /** Chỉ giáo án của user; giáo án của người khác trả rỗng như không tồn tại (404). */
    Optional<WorkoutProgram> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    Optional<WorkoutProgram> findByIdAndTemplateTrue(UUID id);

    @Query(value = """
        select p from WorkoutProgram p where p.userId = :userId and p.template = false and p.deletedAt is null
        order by p.createdAt desc, p.id
        """, countQuery = """
        select count(p) from WorkoutProgram p where p.userId = :userId and p.template = false and p.deletedAt is null
        """)
    Page<WorkoutProgram> findMine(UUID userId, Pageable pageable);

    @Query(value = """
        select p from WorkoutProgram p where p.userId = :userId and p.template = false and p.status = :status
          and p.deletedAt is null
        order by p.createdAt desc, p.id
        """, countQuery = """
        select count(p) from WorkoutProgram p where p.userId = :userId and p.template = false and p.status = :status
          and p.deletedAt is null
        """)
    Page<WorkoutProgram> findMine(UUID userId, ProgramStatus status, Pageable pageable);

    Page<WorkoutProgram> findByTemplateTrueOrderByNameAsc(Pageable pageable);

    List<WorkoutProgram> findByTemplateTrueOrderByNameAsc();

    @Query("select p from WorkoutProgram p where p.userId = :userId and p.template = false "
        + "and p.status = com.viegym.backend.workout.entity.ProgramStatus.ACTIVE and p.deletedAt is null")
    Optional<WorkoutProgram> findActive(UUID userId);

    long countByUserIdAndDeletedAtIsNull(UUID userId);
}
