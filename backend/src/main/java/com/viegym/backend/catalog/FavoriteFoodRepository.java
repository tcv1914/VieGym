package com.viegym.backend.catalog;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface FavoriteFoodRepository extends JpaRepository<FavoriteFood, FavoriteFood.Key> {
    /** Một truy vấn cho cả trang: các bài trong {@code ids} mà user đã thích. */
    @Query("select f.id.foodId from FavoriteFood f where f.id.userId = :userId and f.id.foodId in :ids")
    List<UUID> findFavoriteIds(UUID userId, Collection<UUID> ids);

    /** Idempotent kể cả khi hai request đến cùng lúc. */
    @Modifying
    @Query(value = "insert into favorite_foods (user_id, food_id, created_at) values (:userId, :foodId, now()) "
        + "on conflict do nothing", nativeQuery = true)
    int insertIgnore(UUID userId, UUID foodId);

    @Modifying
    @Query("delete from FavoriteFood f where f.id.userId = :userId and f.id.foodId = :foodId")
    int remove(UUID userId, UUID foodId);
}
