package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.insight.InsightDtos.InsightView;
import com.viegym.backend.ai.insight.InsightDtos.MealSuggestion;
import com.viegym.backend.ai.insight.InsightDtos.MealSuggestionRequest;
import com.viegym.backend.ai.insight.InsightDtos.NutritionRefreshRequest;
import com.viegym.backend.ai.insight.InsightDtos.ProgramSuggestion;
import com.viegym.backend.ai.insight.InsightDtos.ProgramSuggestionRequest;
import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** docs/45 §4, §11.2. Mọi endpoint cần JWT; dữ liệu chỉ của user đang đăng nhập. */
@RestController
@RequestMapping("/api/v1/ai")
public class AiInsightController {
    private final InsightService insightService;
    private final ProgramSuggestionService programService;
    private final MealSuggestionService mealService;

    public AiInsightController(InsightService insightService, ProgramSuggestionService programService,
                               MealSuggestionService mealService) {
        this.insightService = insightService;
        this.programService = programService;
        this.mealService = mealService;
    }

    @GetMapping("/insights/training")
    public InsightView training(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return insightService.training(currentUser.userId());
    }

    @PostMapping("/insights/training/refresh")
    public InsightView refreshTraining(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return insightService.refreshTraining(currentUser.userId());
    }

    @GetMapping("/insights/nutrition")
    public InsightView nutrition(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                 LocalDate date) {
        return insightService.nutrition(currentUser.userId(), date);
    }

    @PostMapping("/insights/nutrition/refresh")
    public InsightView refreshNutrition(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                        @RequestBody(required = false) NutritionRefreshRequest request) {
        return insightService.refreshNutrition(currentUser.userId(), request);
    }

    @PostMapping("/program-suggestions")
    public ProgramSuggestion suggestProgram(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @Valid @RequestBody ProgramSuggestionRequest request) {
        return programService.suggest(currentUser.userId(), request);
    }

    @PostMapping("/meal-suggestions")
    public MealSuggestion suggestMeals(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                       @Valid @RequestBody MealSuggestionRequest request) {
        return mealService.suggest(currentUser.userId(), request);
    }

    @PostMapping("/meal-suggestions/{id}/apply")
    public MealPlanView apply(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return mealService.apply(currentUser.userId(), id);
    }
}
