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

/** Dụng cụ người dùng có (V26). */
@Entity
@Table(name = "user_equipment_preferences")
public class UserEquipmentPreference {
    @EmbeddedId
    private Key id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected UserEquipmentPreference() {
    }

    public UserEquipmentPreference(UUID userId, UUID equipmentId, Instant now) {
        this.id = new Key(userId, equipmentId);
        this.createdAt = now;
    }

    public Key getId() {
        return id;
    }

    public UUID getUserId() {
        return id.userId;
    }

    public UUID getEquipmentId() {
        return id.equipmentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "user_id", nullable = false)
        private UUID userId;

        @Column(name = "equipment_id", nullable = false)
        private UUID equipmentId;

        protected Key() {
        }

        public Key(UUID userId, UUID equipmentId) {
            this.userId = userId;
            this.equipmentId = equipmentId;
        }

        public UUID getUserId() {
            return userId;
        }

        public UUID getEquipmentId() {
            return equipmentId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(equipmentId, k.equipmentId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, equipmentId);
        }
    }
}
