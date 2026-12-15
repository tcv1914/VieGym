package com.viegym.backend.catalog;

import com.viegym.backend.catalog.CatalogDtos.EquipmentPreferences;
import com.viegym.backend.catalog.CatalogDtos.EquipmentSelection;
import com.viegym.backend.catalog.CatalogDtos.Preferences;
import com.viegym.backend.common.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Tùy chọn người dùng và dụng cụ sở hữu (docs/50 §4; API_specs.md §3). */
@Service
public class PreferenceService {
    static final int MAX_LIST_ITEMS = 50;
    static final int MAX_ITEM_LENGTH = 100;
    static final int MAX_OBJECT_KEYS = 50;
    static final int MAX_OBJECT_JSON_LENGTH = 4000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
        .withResolverStyle(ResolverStyle.STRICT);

    private final UserPreferenceRepository preferences;
    private final UserEquipmentPreferenceRepository userEquipment;
    private final CatalogEquipmentRepository equipmentCatalog;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public PreferenceService(UserPreferenceRepository preferences, UserEquipmentPreferenceRepository userEquipment,
                             CatalogEquipmentRepository equipmentCatalog, ObjectMapper objectMapper, Clock clock) {
        this.preferences = preferences;
        this.userEquipment = userEquipment;
        this.equipmentCatalog = equipmentCatalog;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Chưa có thì trả giá trị rỗng mặc định, không ghi database. */
    @Transactional(readOnly = true)
    public Preferences get(UUID userId) {
        return preferences.findByUserId(userId).map(PreferenceService::toDto)
            .orElseGet(() -> new Preferences(List.of(), List.of(), List.of(), Map.of(), Map.of(), null));
    }

    @Transactional
    public Preferences replace(UUID userId, Preferences request) {
        Map<String, String> errors = new LinkedHashMap<>();
        List<String> disliked = stringList("dislikedFoods", request.dislikedFoods(), errors);
        List<String> allergies = stringList("allergies", request.allergies(), errors);
        List<String> dietary = stringList("dietaryConstraints", request.dietaryConstraints(), errors);
        Map<String, Object> meal = object("mealPreferences", request.mealPreferences(), errors);
        Map<String, Object> training = object("trainingPreferences", request.trainingPreferences(), errors);
        LocalTime time = null;
        if (request.preferredTrainingTime() != null && !request.preferredTrainingTime().isBlank()) {
            try {
                time = LocalTime.parse(request.preferredTrainingTime(), TIME);
            } catch (DateTimeParseException e) {
                errors.put("preferredTrainingTime", "Giờ tập phải có dạng HH:mm:ss");
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu không hợp lệ", errors);
        }
        Instant now = Instant.now(clock);
        UserPreference pref = preferences.findByUserId(userId)
            .orElseGet(() -> preferences.save(new UserPreference(userId, now)));
        pref.replace(disliked, allergies, dietary, meal, training, time, now);
        return toDto(pref);
    }

    @Transactional(readOnly = true)
    public EquipmentPreferences equipment(UUID userId) {
        return equipmentView(userId);
    }

    /** Thay toàn bộ tập thiết bị; rỗng hợp lệ. Lần đầu đặt mốc hoàn tất onboarding dụng cụ. */
    @Transactional
    public EquipmentPreferences replaceEquipment(UUID userId, List<UUID> requested) {
        if (requested == null || requested.stream().anyMatch(java.util.Objects::isNull)) {
            throw ApiException.validation("equipmentIds", "equipmentIds là bắt buộc (có thể là mảng rỗng)");
        }
        Set<UUID> wanted = new HashSet<>(requested);
        Set<UUID> active = equipmentCatalog.findByActiveTrueOrderBySortOrderAsc().stream()
            .map(CatalogEquipment::getId).collect(Collectors.toSet());
        if (!active.containsAll(wanted)) {
            throw ApiException.validation("equipmentIds", "Có dụng cụ không tồn tại hoặc đã ngừng sử dụng");
        }
        Instant now = Instant.now(clock);
        Map<UUID, UserEquipmentPreference> current = new HashMap<>();
        userEquipment.findByIdUserId(userId).forEach(p -> current.put(p.getEquipmentId(), p));
        // Chỉ xóa/thêm phần chênh: tránh xóa rồi chèn lại cùng khóa trong một lần flush.
        current.forEach((equipmentId, pref) -> {
            if (!wanted.contains(equipmentId)) {
                userEquipment.delete(pref);
            }
        });
        wanted.stream().filter(id -> !current.containsKey(id))
            .forEach(id -> userEquipment.save(new UserEquipmentPreference(userId, id, now)));
        UserPreference pref = preferences.findByUserId(userId)
            .orElseGet(() -> preferences.save(new UserPreference(userId, now)));
        if (pref.getEquipmentOnboardingCompletedAt() == null) {
            pref.markEquipmentOnboardingCompleted(now);
        }
        userEquipment.flush();
        return equipmentView(userId);
    }

    private EquipmentPreferences equipmentView(UUID userId) {
        Set<UUID> selected = userEquipment.findByIdUserId(userId).stream()
            .map(UserEquipmentPreference::getEquipmentId).collect(Collectors.toSet());
        List<EquipmentSelection> items = equipmentCatalog.findByActiveTrueOrderBySortOrderAsc().stream()
            .map(e -> new EquipmentSelection(e.getId(), e.getCode(), e.getNameVi(), selected.contains(e.getId())))
            .toList();
        // Chỉ trả id còn active, cùng thứ tự danh mục.
        List<UUID> ids = items.stream().filter(EquipmentSelection::selected).map(EquipmentSelection::id).toList();
        boolean completed = preferences.findByUserId(userId)
            .map(p -> p.getEquipmentOnboardingCompletedAt() != null).orElse(false);
        return new EquipmentPreferences(ids, completed, items);
    }

    private static Preferences toDto(UserPreference p) {
        return new Preferences(p.getDislikedFoods(), p.getAllergies(), p.getDietaryConstraints(),
            p.getMealPreferences(), p.getTrainingPreferences(),
            p.getPreferredTrainingTime() == null ? null : p.getPreferredTrainingTime().format(TIME));
    }

    private static List<String> stringList(String field, List<String> value, Map<String, String> errors) {
        if (value == null) {
            return List.of();
        }
        if (value.size() > MAX_LIST_ITEMS) {
            errors.put(field, "Tối đa " + MAX_LIST_ITEMS + " mục");
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < value.size(); i++) {
            String item = value.get(i);
            if (item == null || item.isBlank() || item.length() > MAX_ITEM_LENGTH) {
                errors.put(field + "[" + i + "]", "Mỗi mục là chuỗi không rỗng, tối đa " + MAX_ITEM_LENGTH + " ký tự");
                return List.of();
            }
            out.add(item.strip());
        }
        return out;
    }

    private Map<String, Object> object(String field, Map<String, Object> value, Map<String, String> errors) {
        if (value == null) {
            return Map.of();
        }
        if (value.size() > MAX_OBJECT_KEYS || objectMapper.writeValueAsString(value).length() > MAX_OBJECT_JSON_LENGTH) {
            errors.put(field, "Đối tượng quá lớn (tối đa " + MAX_OBJECT_KEYS + " khóa, "
                + MAX_OBJECT_JSON_LENGTH + " ký tự JSON)");
            return Map.of();
        }
        return value;
    }
}
