package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Bài tập cần dụng cụ nào (V25). */
@Entity
@Table(name = "exercise_equipment")
public class ExerciseEquipmentLink {
    @EmbeddedId
    private Key id;

    @Column(name = "is_required", nullable = false)
    private boolean required = true;

    protected ExerciseEquipmentLink() {
    }

    public ExerciseEquipmentLink(UUID exerciseId, UUID equipmentId, boolean required) {
        this.id = new Key(exerciseId, equipmentId);
        this.required = required;
    }

    public Key getId() {
        return id;
    }

    public UUID getExerciseId() {
        return id.exerciseId;
    }

    public UUID getEquipmentId() {
        return id.equipmentId;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "exercise_id", nullable = false)
        private UUID exerciseId;

        @Column(name = "equipment_id", nullable = false)
        private UUID equipmentId;

        protected Key() {
        }

        public Key(UUID exerciseId, UUID equipmentId) {
            this.exerciseId = exerciseId;
            this.equipmentId = equipmentId;
        }

        public UUID getExerciseId() {
            return exerciseId;
        }

        public UUID getEquipmentId() {
            return equipmentId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(exerciseId, k.exerciseId)
                && Objects.equals(equipmentId, k.equipmentId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(exerciseId, equipmentId);
        }
    }
}
