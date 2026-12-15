package com.viegym.backend.progress;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.progress.ProgressDtos.ProgressSummary;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/progress")
public class ProgressController {
    private final ProgressService service;

    public ProgressController(ProgressService service) {
        this.service = service;
    }

    @GetMapping("/summary")
    public ProgressSummary summary(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.summary(currentUser.userId());
    }
}
