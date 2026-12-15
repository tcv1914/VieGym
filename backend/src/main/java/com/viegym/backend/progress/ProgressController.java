package com.viegym.backend.progress;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.progress.AnalyticsDtos.AnalyticsView;
import com.viegym.backend.progress.AnalyticsDtos.Range;
import com.viegym.backend.progress.AnalyticsDtos.RecoveryItem;
import com.viegym.backend.progress.ProgressDtos.ProgressSummary;
import com.viegym.backend.workout.ScheduleStateService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/progress")
public class ProgressController {
    private final ProgressService service;
    private final AnalyticsService analytics;
    private final ScheduleStateService states;

    public ProgressController(ProgressService service, AnalyticsService analytics, ScheduleStateService states) {
        this.service = service;
        this.analytics = analytics;
        this.states = states;
    }

    @GetMapping("/summary")
    public ProgressSummary summary(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.summary(currentUser.userId());
    }

    /** docs/53 D7 (mở rộng cho MH28). Materialize MISSED trước để completion đúng. */
    @GetMapping("/analytics")
    public AnalyticsView analytics(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                   @RequestParam(defaultValue = "WEEK") Range range) {
        states.materializeMissed(currentUser.userId());
        return analytics.analytics(currentUser.userId(), range);
    }

    /** docs/53 D8: một phần tử mỗi nhóm cơ chính. */
    @GetMapping("/recovery")
    public List<RecoveryItem> recovery(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return analytics.recovery(currentUser.userId());
    }
}
