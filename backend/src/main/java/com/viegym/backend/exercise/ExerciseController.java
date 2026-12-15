package com.viegym.backend.exercise;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.dto.ExerciseDetail;
import com.viegym.backend.exercise.dto.ExerciseFilters;
import com.viegym.backend.exercise.dto.ExerciseSummary;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.MuscleGroup;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thư viện bài tập (docs/50 §4). GET danh sách/chi tiết công khai; JWT tùy chọn để tính {@code favorite} và
 * ưu tiên bài hợp thiết bị (SecurityConfig). {@code user} là null khi ẩn danh.
 */
@RestController
@RequestMapping("/api/v1")
public class ExerciseController {
    private final ExerciseService service;

    public ExerciseController(ExerciseService service) {
        this.service = service;
    }

    /**
     * {@code keyword}, {@code muscleGroup}, {@code equipment} (enum cũ) là alias deprecated. Enum sai, UUID sai,
     * page/size không phải số → 400 qua GlobalExceptionHandler.
     */
    @GetMapping("/exercises")
    public PageResponse<ExerciseSummary> list(@AuthenticationPrincipal AuthenticatedUser user,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) UUID muscleGroupId,
                                              @RequestParam(required = false) UUID equipmentId,
                                              @RequestParam(required = false) Difficulty difficulty,
                                              @RequestParam(required = false) Boolean compatibleWithMyEquipment,
                                              @RequestParam(required = false) String sort,
                                              @RequestParam(required = false) MuscleGroup muscleGroup,
                                              @RequestParam(required = false) Equipment equipment,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        var params = new ExerciseService.ListParams(q, keyword, muscleGroup, equipment, difficulty, muscleGroupId,
            equipmentId, Boolean.TRUE.equals(compatibleWithMyEquipment), sort, page, size);
        return service.search(userId(user), params);
    }

    @GetMapping("/exercises/{id}")
    public ExerciseDetail get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(userId(user), id);
    }

    @GetMapping("/exercises/{id}/alternatives")
    public List<ExerciseSummary> alternatives(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                              @RequestParam(required = false) Integer limit) {
        return service.alternatives(user.userId(), id, limit);
    }

    @GetMapping("/exercise-filters")
    public ExerciseFilters filters() {
        return service.filters();
    }

    @GetMapping("/favorite-exercises")
    public PageResponse<ExerciseSummary> favorites(@AuthenticationPrincipal AuthenticatedUser user,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return service.favorites(user.userId(), q, page, size);
    }

    @PutMapping("/favorite-exercises/{exerciseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addFavorite(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID exerciseId) {
        service.addFavorite(user.userId(), exerciseId);
    }

    @DeleteMapping("/favorite-exercises/{exerciseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFavorite(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID exerciseId) {
        service.removeFavorite(user.userId(), exerciseId);
    }

    private static UUID userId(AuthenticatedUser user) {
        return user == null ? null : user.userId();
    }
}
