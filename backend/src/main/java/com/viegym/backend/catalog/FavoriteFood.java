package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Món ăn yêu thích của người dùng (V26). */
@Entity
@Table(name = "favorite_foods")
public class FavoriteFood {
    @EmbeddedId
    private Key id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FavoriteFood() {
    }

    public FavoriteFood(UUID userId, UUID foodId, Instant now) {
        this.id = new Key(userId, foodId);
        this.createdAt = now;
    }

    public Key getId() {
        return id;
    }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "user_id", nullable = false)
        private UUID userId;

        @Column(name = "food_id", nullable = false)
        private UUID foodId;

        protected Key() {
        }

        public Key(UUID userId, UUID foodId) {
            this.userId = userId;
            this.foodId = foodId;
        }

        public UUID getUserId() {
            return userId;
        }

        public UUID getExerciseId() {
            return foodId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(foodId, k.foodId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, foodId);
        }
    }
}
