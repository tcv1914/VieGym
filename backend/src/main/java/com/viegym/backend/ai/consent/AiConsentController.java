package com.viegym.backend.ai.consent;

import com.viegym.backend.ai.consent.AiConsentService.ConsentView;
import com.viegym.backend.ai.consent.AiConsentService.UpdateRequest;
import com.viegym.backend.common.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API_specs.md §6 {@code GET/PUT /ai/consent} (docs/54 §3). */
@RestController
@RequestMapping("/api/v1/ai/consent")
public class AiConsentController {
    private final AiConsentService service;

    public AiConsentController(AiConsentService service) {
        this.service = service;
    }

    @GetMapping
    public ConsentView get(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.get(currentUser.userId());
    }

    @PutMapping
    public ConsentView update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                              @RequestBody UpdateRequest request) {
        return service.update(currentUser.userId(), request);
    }
}
