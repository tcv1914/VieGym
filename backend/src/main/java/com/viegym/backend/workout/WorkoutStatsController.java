package com.viegym.backend.workout;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.workout.dto.LogDtos.ExerciseProgress;
import com.viegym.backend.workout.dto.LogDtos.RecordList;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Kỷ lục cá nhân và tiến bộ theo bài (docs/05 §8, docs/42 F4–F5). Chỉ dữ liệu của user hiện tại. */
@RestController
@RequestMapping("/api/v1")
public class WorkoutStatsController {
    private final WorkoutStatsService service;

    public WorkoutStatsController(WorkoutStatsService service) {
        this.service = service;
    }

    @GetMapping("/workout-records")
    public RecordList records(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.records(currentUser.userId());
    }

    @GetMapping("/exercises/{exerciseId}/progress")
    public ExerciseProgress progress(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                     @PathVariable UUID exerciseId,
                                     @RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        return service.progress(currentUser.userId(), exerciseId, from, to);
    }
}
