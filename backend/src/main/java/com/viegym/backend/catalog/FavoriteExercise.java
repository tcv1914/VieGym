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

/** Bài tập yêu thích của người dùng (V26). */
@Entity
@Table(name = "favorite_exercises")
public class FavoriteExercise {
    @EmbeddedId
    private Key id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FavoriteExercise() {
    }

    public FavoriteExercise(UUID userId, UUID exerciseId, Instant now) {
        this.id = new Key(userId, exerciseId);
        this.createdAt = now;
    }

    public Key getId() {
        return id;
    }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "user_id", nullable = false)
        private UUID userId;

        @Column(name = "exercise_id", nullable = false)
        private UUID exerciseId;

        protected Key() {
        }

        public Key(UUID userId, UUID exerciseId) {
            this.userId = userId;
            this.exerciseId = exerciseId;
        }

        public UUID getUserId() {
            return userId;
        }

        public UUID getExerciseId() {
            return exerciseId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(exerciseId, k.exerciseId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, exerciseId);
        }
    }
}
