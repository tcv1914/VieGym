package com.viegym.backend.user;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.user.UserDtos.MeResponse;
import com.viegym.backend.user.UserDtos.UpdateMeRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ID lấy từ phiên đã xác minh; không có tham số userId. */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    private final UserProfileService service;

    public UserController(UserProfileService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return service.me(currentUser.userId());
    }

    @PutMapping("/me")
    public MeResponse update(@AuthenticationPrincipal AuthenticatedUser currentUser,
                             @Valid @RequestBody UpdateMeRequest request) {
        return service.update(currentUser.userId(), request);
    }
}
