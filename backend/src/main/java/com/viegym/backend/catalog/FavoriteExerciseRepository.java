package com.viegym.backend.catalog;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface FavoriteExerciseRepository extends JpaRepository<FavoriteExercise, FavoriteExercise.Key> {
    /** Một truy vấn cho cả trang: các bài trong {@code ids} mà user đã thích. */
    @Query("select f.id.exerciseId from FavoriteExercise f where f.id.userId = :userId and f.id.exerciseId in :ids")
    List<UUID> findFavoriteIds(UUID userId, Collection<UUID> ids);

    /** Idempotent kể cả khi hai request đến cùng lúc. */
    @Modifying
    @Query(value = "insert into favorite_exercises (user_id, exercise_id, created_at) values (:userId, :exerciseId, now()) "
        + "on conflict do nothing", nativeQuery = true)
    int insertIgnore(UUID userId, UUID exerciseId);

    @Modifying
    @Query("delete from FavoriteExercise f where f.id.userId = :userId and f.id.exerciseId = :exerciseId")
    int remove(UUID userId, UUID exerciseId);
}
