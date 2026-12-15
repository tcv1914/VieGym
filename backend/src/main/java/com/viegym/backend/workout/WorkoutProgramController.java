package com.viegym.backend.workout;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.workout.dto.ProgramDtos.CopyTemplateRequest;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramDetail;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramRequest;
import com.viegym.backend.workout.dto.ProgramDtos.ProgramSummary;
import com.viegym.backend.workout.entity.ProgramStatus;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API_specs §4 "Workout program CRUD" + mẫu giáo án (docs/53 D2). Chủ sở hữu luôn lấy từ token. */
@RestController
@RequestMapping("/api/v1/workout-programs")
public class WorkoutProgramController {
    private final WorkoutProgramService service;

    public WorkoutProgramController(WorkoutProgramService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ProgramSummary> list(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                             @RequestParam(required = false) ProgramStatus status,
                                             @RequestParam(required = false) String scope,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return service.list(currentUser.userId(), status, scope, page, size);
    }

    @GetMapping("/templates")
    public PageResponse<ProgramSummary> templates(@RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "50") int size) {
        return service.templates(page, size);
    }

    @PostMapping("/templates/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    public ProgramDetail copyTemplate(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                                      @Valid @RequestBody(required = false) CopyTemplateRequest request) {
        return service.copyTemplate(currentUser.userId(), id, request);
    }

    @GetMapping("/{id}")
    public ProgramDetail get(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.get(currentUser.userId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProgramDetail create(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                @Valid @RequestBody ProgramRequest request) {
        return service.create(currentUser.userId(), request);
    }

    @PutMapping("/{id}")
    public ProgramDetail update(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id,
                                @Valid @RequestBody ProgramRequest request) {
        return service.update(currentUser.userId(), id, request);
    }

    /** ARCHIVED + deleted_at, bảo toàn lịch sử. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        service.delete(currentUser.userId(), id);
    }

    /** Cũ: kích hoạt mà không gửi lại cả giáo án. */
    @PostMapping("/{id}/activate")
    public ProgramDetail activate(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable UUID id) {
        return service.activate(currentUser.userId(), id);
    }
}
