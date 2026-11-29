package com.viegym.backend.workout;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.workout.dto.CalendarDtos.CalendarView;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lịch tháng và chuỗi ngày tập (docs/05 §8, docs/43). Chỉ dữ liệu của user hiện tại. */
@RestController
@RequestMapping("/api/v1")
public class WorkoutCalendarController {
    private final WorkoutCalendarService service;

    public WorkoutCalendarController(WorkoutCalendarService service) {
        this.service = service;
    }

    @GetMapping("/workout-calendar")
    public CalendarView calendar(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                 @RequestParam(required = false) String month) {
        return service.calendar(currentUser.userId(), month);
    }
}
