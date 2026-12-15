package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Bài tập tác động nhóm cơ nào, chính hay phụ (V25; PK gồm cả role theo database.md §6.1). */
@Entity
@Table(name = "exercise_muscle_groups")
public class ExerciseMuscleLink {
    public static final String PRIMARY = "PRIMARY";
    public static final String SECONDARY = "SECONDARY";

    @EmbeddedId
    private Key id;

    protected ExerciseMuscleLink() {
    }

    public ExerciseMuscleLink(UUID exerciseId, UUID muscleGroupId, String role) {
        this.id = new Key(exerciseId, muscleGroupId, role);
    }

    public Key getId() {
        return id;
    }

    public UUID getExerciseId() {
        return id.exerciseId;
    }

    public UUID getMuscleGroupId() {
        return id.muscleGroupId;
    }

    public String getRole() {
        return id.role;
    }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "exercise_id", nullable = false)
        private UUID exerciseId;

        @Column(name = "muscle_group_id", nullable = false)
        private UUID muscleGroupId;

        @Column(nullable = false, length = 10)
        private String role;

        protected Key() {
        }

        public Key(UUID exerciseId, UUID muscleGroupId, String role) {
            this.exerciseId = exerciseId;
            this.muscleGroupId = muscleGroupId;
            this.role = role;
        }

        public UUID getExerciseId() {
            return exerciseId;
        }

        public UUID getMuscleGroupId() {
            return muscleGroupId;
        }

        public String getRole() {
            return role;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(exerciseId, k.exerciseId)
                && Objects.equals(muscleGroupId, k.muscleGroupId) && Objects.equals(role, k.role);
        }

        @Override
        public int hashCode() {
            return Objects.hash(exerciseId, muscleGroupId, role);
        }
    }
}
