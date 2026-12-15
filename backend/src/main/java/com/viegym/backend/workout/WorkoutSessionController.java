package com.viegym.backend.workout;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.ApiEnvelope;
import com.viegym.backend.workout.dto.LogDtos.LogDetail;
import com.viegym.backend.workout.dto.SessionDtos.DiscardRequest;
import com.viegym.backend.workout.dto.SessionDtos.FinishRequest;
import com.viegym.backend.workout.dto.SessionDtos.SessionView;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API_specs §4 workout session, contract docs/53 §3. Header {@code Idempotency-Key} tùy chọn cho start/finish. */
@RestController
@RequestMapping("/api/v1/workout-sessions")
public class WorkoutSessionController {
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final WorkoutSessionService service;

    public WorkoutSessionController(WorkoutSessionService service) {
        this.service = service;
    }

    @PostMapping("/{scheduleId}/start")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionView start(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID scheduleId,
                             @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key) {
        return service.start(currentUser.userId(), scheduleId, key);
    }

    /** Mở rộng (D4): session IN_PROGRESS/PAUSED của user, hoặc {@code data: null}. */
    @GetMapping("/active")
    public ApiEnvelope<SessionView> active(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ApiEnvelope.ok(service.active(currentUser.userId()));
    }

    @GetMapping("/{id}")
    public SessionView get(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.get(currentUser.userId(), id);
    }

    @PostMapping("/{id}/pause")
    public SessionView pause(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.pause(currentUser.userId(), id);
    }

    @PostMapping("/{id}/resume")
    public SessionView resume(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.resume(currentUser.userId(), id);
    }

    @PostMapping("/{id}/finish")
    @ResponseStatus(HttpStatus.CREATED)
    public LogDetail finish(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                            @Valid @RequestBody FinishRequest request,
                            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key) {
        return service.finish(currentUser.userId(), id, request, key);
    }

    @PostMapping("/{id}/discard")
    public SessionView discard(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                               @Valid @RequestBody(required = false) DiscardRequest request) {
        return service.discard(currentUser.userId(), id, request == null ? null : request.reason());
    }
}
