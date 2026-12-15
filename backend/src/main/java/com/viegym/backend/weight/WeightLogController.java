package com.viegym.backend.weight;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.weight.WeightLogDtos.PutResult;
import com.viegym.backend.weight.WeightLogDtos.PutWeightLogRequest;
import com.viegym.backend.weight.WeightLogDtos.PutWeightLogResponse;
import com.viegym.backend.weight.WeightLogDtos.Trend;
import com.viegym.backend.weight.WeightLogDtos.WeightLogItem;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API_specs.md §3. Natural key là {@code loggedDate} (ngày theo timezone user); không có id ở path. */
@RestController
@RequestMapping("/api/v1/weight-logs")
public class WeightLogController {
    private final WeightLogService service;

    public WeightLogController(WeightLogService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<WeightLogItem> list(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                            @RequestParam(required = false) LocalDate from,
                                            @RequestParam(required = false) LocalDate to,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer size,
                                            @RequestParam(required = false) String sort) {
        return service.list(currentUser.userId(), from, to, page, size, sort);
    }

    @GetMapping("/trend")
    public Trend trend(@AuthenticationPrincipal AuthenticatedUser currentUser,
                       @RequestParam(required = false) Integer days) {
        return service.trend(currentUser.userId(), days);
    }

    /** 201 khi tạo mới, 200 khi đã có (kể cả retry cùng payload). */
    @PutMapping("/{loggedDate}")
    public ResponseEntity<PutWeightLogResponse> put(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                                    @PathVariable LocalDate loggedDate,
                                                    @Valid @RequestBody PutWeightLogRequest request) {
        PutResult result = service.put(currentUser.userId(), loggedDate, request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @DeleteMapping("/{loggedDate}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser currentUser, @PathVariable LocalDate loggedDate) {
        service.delete(currentUser.userId(), loggedDate);
    }
}
