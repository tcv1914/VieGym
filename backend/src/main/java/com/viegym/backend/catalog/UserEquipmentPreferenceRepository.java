package com.viegym.backend.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserEquipmentPreferenceRepository
    extends JpaRepository<UserEquipmentPreference, UserEquipmentPreference.Key> {
    List<UserEquipmentPreference> findByIdUserId(UUID userId);

    void deleteByIdUserId(UUID userId);
}
