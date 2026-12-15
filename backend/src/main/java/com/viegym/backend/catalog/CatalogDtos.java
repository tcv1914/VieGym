package com.viegym.backend.catalog;

import java.util.List;
import java.util.UUID;

/** Response catalog dùng chung (docs/50 §4). */
public final class CatalogDtos {
    private CatalogDtos() {
    }

    public record MuscleGroupItem(UUID id, String code, String name, String nameEn, String region) {
    }

    public record EquipmentItem(UUID id, String code, String name, String nameEn) {
    }

    public record EquipmentSelection(UUID id, String code, String name, boolean selected) {
    }

    public record EquipmentPreferences(List<UUID> selectedEquipmentIds, boolean onboardingCompleted,
                                       List<EquipmentSelection> equipment) {
    }

    public record EquipmentPreferencesRequest(List<UUID> equipmentIds) {
    }

    /** Document tùy chọn; PUT thay toàn bộ. {@code preferredTrainingTime} dạng HH:mm:ss. */
    public record Preferences(List<String> dislikedFoods, List<String> allergies, List<String> dietaryConstraints,
                              java.util.Map<String, Object> mealPreferences,
                              java.util.Map<String, Object> trainingPreferences, String preferredTrainingTime) {
    }
}
