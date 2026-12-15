package com.viegym.backend.catalog;

import com.viegym.backend.catalog.CatalogDtos.EquipmentItem;
import com.viegym.backend.catalog.CatalogDtos.MuscleGroupItem;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Danh mục công khai (docs/50 §4): nhóm cơ và dụng cụ đang dùng, theo sort_order. */
@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final CatalogMuscleGroupRepository muscleGroups;
    private final CatalogEquipmentRepository equipment;

    public CatalogController(CatalogMuscleGroupRepository muscleGroups, CatalogEquipmentRepository equipment) {
        this.muscleGroups = muscleGroups;
        this.equipment = equipment;
    }

    @GetMapping("/muscle-groups")
    @Transactional(readOnly = true)
    public List<MuscleGroupItem> muscleGroups() {
        return muscleGroups.findByActiveTrueOrderBySortOrderAsc().stream()
            .map(m -> new MuscleGroupItem(m.getId(), m.getCode(), m.getNameVi(), m.getNameEn(), m.getRegion()))
            .toList();
    }

    @GetMapping("/equipment")
    @Transactional(readOnly = true)
    public List<EquipmentItem> equipment() {
        return equipment.findByActiveTrueOrderBySortOrderAsc().stream()
            .map(e -> new EquipmentItem(e.getId(), e.getCode(), e.getNameVi(), e.getNameEn()))
            .toList();
    }
}
