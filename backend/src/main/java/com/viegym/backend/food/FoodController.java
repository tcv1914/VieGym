package com.viegym.backend.food;

import com.viegym.backend.common.security.AuthenticatedUser;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.food.dto.FoodDtos.FoodDetail;
import com.viegym.backend.food.dto.FoodDtos.FoodFilters;
import com.viegym.backend.food.dto.FoodDtos.FoodSummary;
import com.viegym.backend.food.dto.FoodDtos.Option;
import com.viegym.backend.food.entity.FoodRegion;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** docs/50 §4, docs/05 §9. Cần đăng nhập (mặc định của SecurityConfig). Vùng lạ / page sai kiểu → 400. */
@RestController
@RequestMapping("/api/v1")
public class FoodController {
    private final FoodService service;

    public FoodController(FoodService service) {
        this.service = service;
    }

    /** {@code keyword} (alias cũ của q) và {@code region} là deprecated. */
    @GetMapping("/foods")
    public PageResponse<FoodSummary> list(@AuthenticationPrincipal AuthenticatedUser user,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String category,
                                          @RequestParam(required = false) FoodRegion region,
                                          @RequestParam(required = false) String sort,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return service.search(user.userId(), q, keyword, category, region, sort, page, size);
    }

    @GetMapping("/foods/{id}")
    public FoodDetail get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user.userId(), id);
    }

    @GetMapping("/food-categories")
    public List<Option> categories() {
        return service.categories();
    }

    @GetMapping("/food-filters")
    public FoodFilters filters() {
        return service.filters();
    }

    @GetMapping("/favorite-foods")
    public PageResponse<FoodSummary> favorites(@AuthenticationPrincipal AuthenticatedUser user,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return service.favorites(user.userId(), q, page, size);
    }

    @PutMapping("/favorite-foods/{foodId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addFavorite(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID foodId) {
        service.addFavorite(user.userId(), foodId);
    }

    @DeleteMapping("/favorite-foods/{foodId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFavorite(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID foodId) {
        service.removeFavorite(user.userId(), foodId);
    }
}
