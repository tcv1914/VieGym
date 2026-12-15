package com.viegym.backend.catalog;

import com.viegym.backend.catalog.CatalogDtos.EquipmentPreferences;
import com.viegym.backend.catalog.CatalogDtos.EquipmentPreferencesRequest;
import com.viegym.backend.catalog.CatalogDtos.Preferences;
import com.viegym.backend.common.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tùy chọn người dùng (docs/50 §4); mọi endpoint cần đăng nhập. */
@RestController
@RequestMapping("/api/v1/preferences")
public class PreferenceController {
    private final PreferenceService service;

    public PreferenceController(PreferenceService service) {
        this.service = service;
    }

    @GetMapping
    public Preferences get(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.get(user.userId());
    }

    @PutMapping
    public Preferences replace(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody Preferences body) {
        return service.replace(user.userId(), body);
    }

    @GetMapping("/equipment")
    public EquipmentPreferences equipment(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.equipment(user.userId());
    }

    @PutMapping("/equipment")
    public EquipmentPreferences replaceEquipment(@AuthenticationPrincipal AuthenticatedUser user,
                                                 @RequestBody EquipmentPreferencesRequest body) {
        return service.replaceEquipment(user.userId(), body.equipmentIds());
    }
}
