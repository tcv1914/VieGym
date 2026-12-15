package com.viegym.backend.meal;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.meal.dto.MealTemplateDtos.ApplyRequest;
import com.viegym.backend.meal.dto.MealTemplateDtos.ApplyResult;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateList;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateRequest;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateView;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API_specs §5 "Meal template contract". Mẫu của người khác → 404. */
@RestController
@RequestMapping("/api/v1/meal-templates")
public class MealTemplateController {
    private final MealTemplateService service;

    public MealTemplateController(MealTemplateService service) {
        this.service = service;
    }

    @GetMapping
    public TemplateList list(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.list(currentUser.userId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TemplateView create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                               @Valid @RequestBody TemplateRequest request) {
        return service.create(currentUser.userId(), request);
    }

    @GetMapping("/{id}")
    public TemplateView get(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.get(currentUser.userId(), id);
    }

    @PutMapping("/{id}")
    public TemplateView update(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                               @Valid @RequestBody TemplateRequest request) {
        return service.update(currentUser.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        service.delete(currentUser.userId(), id);
    }

    @PostMapping("/{id}/apply")
    public ApplyResult apply(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                             @Valid @RequestBody ApplyRequest request) {
        return service.apply(currentUser.userId(), id, request);
    }
}
