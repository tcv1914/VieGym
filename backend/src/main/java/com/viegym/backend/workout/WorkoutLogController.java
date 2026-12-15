package com.viegym.backend.workout;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.workout.dto.LogDtos.ExerciseProgress;
import com.viegym.backend.workout.dto.LogDtos.LogDetail;
import com.viegym.backend.workout.dto.LogDtos.LogSummary;
import com.viegym.backend.workout.dto.LogDtos.PersonalRecordItem;
import com.viegym.backend.workout.entity.RecordType;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lịch sử buổi tập (chỉ đọc: log sinh ra từ finish session, docs/53 D10), kỷ lục cá nhân và tiến bộ theo bài.
 * Chỉ dữ liệu của user hiện tại.
 */
@RestController
@RequestMapping("/api/v1")
public class WorkoutLogController {
    private final WorkoutLogService service;

    public WorkoutLogController(WorkoutLogService service) {
        this.service = service;
    }

    @GetMapping("/workout-logs")
    public PageResponse<LogSummary> list(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                         @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to,
                                         @RequestParam(required = false) UUID exerciseId,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size,
                                         @RequestParam(required = false) String sort) {
        return service.list(currentUser.userId(), from, to, exerciseId, page, size, sort);
    }

    @GetMapping("/workout-logs/{id}")
    public LogDetail get(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.get(currentUser.userId(), id);
    }

    @GetMapping("/personal-records")
    public PageResponse<PersonalRecordItem> records(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @RequestParam(required = false) UUID exerciseId,
                                                    @RequestParam(required = false) RecordType type,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "50") int size) {
        return service.records(currentUser.userId(), exerciseId, type, page, size);
    }

    @GetMapping("/exercises/{exerciseId}/progress")
    public ExerciseProgress progress(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                     @PathVariable UUID exerciseId,
                                     @RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        return service.progress(currentUser.userId(), exerciseId, from, to);
    }
}
