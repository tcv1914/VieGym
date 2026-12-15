package com.viegym.backend.health;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.health.dto.HealthDtos.CreateHealthProfileRequest;
import com.viegym.backend.health.dto.HealthDtos.HealthProfileResult;
import com.viegym.backend.health.dto.HealthDtos.MetricsView;
import com.viegym.backend.health.dto.HealthDtos.UpdateHealthProfileRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API_specs.md §3. Chỉ hồ sơ của user hiện tại; không có tham số userId. */
@RestController
@RequestMapping("/api/v1/health")
public class HealthProfileController {
    private final HealthProfileService service;

    public HealthProfileController(HealthProfileService service) {
        this.service = service;
    }

    @GetMapping("/profile")
    public HealthProfileResult get(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.get(currentUser.userId());
    }

    @PostMapping("/profile")
    @ResponseStatus(HttpStatus.CREATED)
    public HealthProfileResult create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                      @Valid @RequestBody CreateHealthProfileRequest request) {
        return service.create(currentUser.userId(), request);
    }

    @PutMapping("/profile")
    public HealthProfileResult update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                      @Valid @RequestBody UpdateHealthProfileRequest request) {
        return service.update(currentUser.userId(), request);
    }

    @GetMapping("/metrics")
    public MetricsView metrics(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.metrics(currentUser.userId());
    }
}
