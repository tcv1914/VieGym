package com.viegym.backend.meal;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.meal.dto.MealDtos.EatenRequest;
import com.viegym.backend.meal.dto.MealDtos.EntryRequest;
import com.viegym.backend.meal.dto.MealDtos.EntryUpdateRequest;
import com.viegym.backend.meal.dto.MealDtos.MealEatenRequest;
import com.viegym.backend.meal.dto.MealDtos.MealPlanResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * docs/54 §3 (API_specs §5). Ngày nằm trên path. Mọi thao tác ghi trả toàn bộ thực đơn của ngày để app cập nhật
 * tổng ngay (DELETE trả 200 + thực đơn, không 204). Mục của người khác → 404.
 */
@RestController
@RequestMapping("/api/v1/meal-plans")
public class MealPlanController {
    private final MealPlanService service;

    public MealPlanController(MealPlanService service) {
        this.service = service;
    }

    @GetMapping
    public MealPlanResponse get(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @RequestParam(required = false) LocalDate date) {
        return service.getPlan(currentUser.userId(), date);
    }

    @PostMapping("/{date}/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public MealPlanResponse add(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable LocalDate date,
                                @Valid @RequestBody EntryRequest request) {
        return service.addEntry(currentUser.userId(), date, request);
    }

    @PutMapping("/{date}/entries/{id}")
    public MealPlanResponse update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                   @PathVariable LocalDate date, @PathVariable UUID id,
                                   @Valid @RequestBody EntryUpdateRequest request) {
        return service.updateEntry(currentUser.userId(), date, id, request);
    }

    @DeleteMapping("/{date}/entries/{id}")
    public MealPlanResponse delete(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                   @PathVariable LocalDate date, @PathVariable UUID id) {
        return service.deleteEntry(currentUser.userId(), date, id);
    }

    @PutMapping("/entries/{id}/eaten")
    public MealPlanResponse setEaten(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                                     @Valid @RequestBody EatenRequest request) {
        return service.setEaten(currentUser.userId(), id, request.eaten());
    }

    @PutMapping("/eaten")
    public MealPlanResponse setMealEaten(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                         @Valid @RequestBody MealEatenRequest request) {
        return service.setMealEaten(currentUser.userId(), request);
    }
}
