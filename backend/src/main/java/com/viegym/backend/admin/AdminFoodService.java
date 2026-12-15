package com.viegym.backend.admin;

import com.viegym.backend.admin.AdminDtos.AdminFoodDetail;
import com.viegym.backend.admin.AdminDtos.AdminFoodItem;
import com.viegym.backend.admin.AdminDtos.AdminFoodOptions;
import com.viegym.backend.admin.AdminDtos.FoodRequest;
import com.viegym.backend.admin.audit.AdminAudit;
import com.viegym.backend.admin.audit.AuditLog.Action;
import com.viegym.backend.admin.audit.AuditLog.EntityType;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.SearchText;
import com.viegym.backend.food.dto.FoodDtos.Option;
import com.viegym.backend.food.entity.DataQuality;
import com.viegym.backend.food.entity.Food;
import com.viegym.backend.food.entity.FoodCategory;
import com.viegym.backend.food.entity.FoodRegion;
import com.viegym.backend.food.entity.FoodValues;
import com.viegym.backend.food.repository.FoodCategoryRepository;
import com.viegym.backend.food.repository.FoodRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin quản lý món (docs/31 §3, API_specs Admin Food CRUD). Xóa = xóa mềm. Sửa món không đụng
 * snapshot trong meal_entries (NUT-BR05) — chỉ tăng revision để bản ghi mới biết số liệu đã đổi.
 */
@Service
public class AdminFoodService {
    /** Cùng ngưỡng với seed (docs/20 §4): lệch hơn thì không được hiển thị. */
    static final BigDecimal ATWATER_TOLERANCE = new BigDecimal("0.15");
    private static final Sort ORDER = Sort.by("nameSearch", "id");

    private final FoodRepository foodRepository;
    private final FoodCategoryRepository categoryRepository;
    private final AdminAudit audit;
    private final Clock clock;

    public AdminFoodService(FoodRepository foodRepository, FoodCategoryRepository categoryRepository,
                            AdminAudit audit, Clock clock) {
        this.foodRepository = foodRepository;
        this.categoryRepository = categoryRepository;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminFoodItem> search(String q, String category, String visibility,
                                              boolean includeDeleted, int page, int size) {
        AdminSupport.checkPage(page, size);
        String normalized = AdminSupport.normalizedKeyword(q);
        if (visibility != null && !visibility.equals("PUBLIC") && !visibility.equals("HIDDEN")) {
            throw ApiException.validation("visibility", "Trạng thái là PUBLIC hoặc HIDDEN");
        }
        String categoryName = category == null || category.isBlank() ? null : category.strip().toLowerCase(Locale.ROOT);
        Specification<Food> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!includeDeleted) {
                predicates.add(cb.isNull(root.get("deletedAt")));
            }
            if (!normalized.isEmpty()) {
                String pattern = "%" + SearchText.escapeLike(normalized) + "%";
                predicates.add(cb.or(
                    cb.like(root.get("nameSearch"), pattern, SearchText.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get("code")), pattern, SearchText.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get("slug")), pattern, SearchText.LIKE_ESCAPE)));
            }
            if (categoryName != null) {
                predicates.add(cb.equal(cb.lower(root.get("categoryName")), categoryName));
            }
            if (visibility != null) {
                predicates.add(cb.equal(root.get("visibility"), visibility));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return PageResponse.of(foodRepository.findAll(spec, PageRequest.of(page, size, ORDER)), f ->
            new AdminFoodItem(f.getId(), f.getCode(), f.getName(), f.getNameEn(), f.getSlug(), f.getCategoryName(),
                f.getServingAmount(), f.getServingUnitValue(), f.getGramsPerServing(), f.getKcalPerServing(),
                f.isEstimated(), f.getVisibility(), f.isDeleted(), f.getRevision()));
    }

    @Transactional(readOnly = true)
    public AdminFoodDetail get(UUID id) {
        return toDetail(foodRepository.findWithCategory(id).orElseThrow(AdminFoodService::notFound));
    }

    @Transactional(readOnly = true)
    public AdminFoodOptions options() {
        List<Option> categories = categoryRepository.findAll(Sort.by("sortOrder")).stream()
            .map(c -> new Option(c.getCode(), c.getName())).toList();
        List<Option> regions = Arrays.stream(FoodRegion.values()).map(r -> new Option(r.name(), r.label())).toList();
        return new AdminFoodOptions(categories, regions, List.of(DataQuality.values()), List.of("g", "ml"));
    }

    @Transactional
    public AdminFoodDetail create(UUID actorId, FoodRequest request) {
        AdminSupport.checkRevisionPresence(request.revision(), true);
        FoodValues values = toValues(request, null, null);
        Food food;
        try {
            food = foodRepository.saveAndFlush(new Food(AdminSupport.newCode("ADM-"), values, clock.instant()));
        } catch (DataIntegrityViolationException ex) {
            throw slugTaken();
        }
        audit.record(actorId, Action.CREATE, EntityType.FOOD, food.getId(), null, null);
        return toDetail(food);
    }

    @Transactional
    public AdminFoodDetail update(UUID actorId, UUID id, FoodRequest request) {
        AdminSupport.checkRevisionPresence(request.revision(), false);
        Food food = foodRepository.findForUpdate(id).orElseThrow(AdminFoodService::notFound);
        if (food.isDeleted()) {
            throw notFound();
        }
        if (request.revision() != food.getRevision()) {
            throw AdminSupport.revisionConflict(food.getRevision());
        }
        FoodValues before = food.values();
        FoodValues after = toValues(request, id, food.getSlug());
        List<String> changed = AdminAudit.diff(before, after);
        if (changed.isEmpty()) {
            return toDetail(food);
        }
        food.update(after, clock.instant());
        try {
            foodRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw slugTaken();
        }
        audit.record(actorId, action(changed, "PUBLIC".equals(after.visibility())), EntityType.FOOD, food.getId(),
            null, changed);
        return toDetail(food);
    }

    /** Xóa mềm; gọi lại trên món đã xóa là no-op. */
    @Transactional
    public void delete(UUID actorId, UUID id) {
        Food food = foodRepository.findForUpdate(id).orElseThrow(AdminFoodService::notFound);
        if (food.isDeleted()) {
            return;
        }
        food.softDelete(clock.instant());
        foodRepository.flush();
        audit.record(actorId, Action.DEACTIVATE, EntityType.FOOD, id, null, List.of("deleted"));
    }

    /** Chỉ đổi hiển thị → ACTIVATE/DEACTIVATE; có trường khác đổi → UPDATE (changedFields có "visibility"). */
    static Action action(List<String> changed, boolean publicNow) {
        if (changed.size() == 1 && changed.get(0).equals("visibility")) {
            return publicNow ? Action.ACTIVATE : Action.DEACTIVATE;
        }
        return Action.UPDATE;
    }

    private FoodValues toValues(FoodRequest r, UUID currentId, String currentSlug) {
        String slug;
        if (r.slug() != null) {
            boolean taken = currentId == null ? foodRepository.existsBySlug(r.slug())
                : foodRepository.existsBySlugAndIdNot(r.slug(), currentId);
            if (taken) {
                throw slugTaken();
            }
            slug = r.slug();
        } else if (currentSlug != null) {
            slug = currentSlug;
        } else {
            slug = AdminSupport.uniqueSlug(AdminSupport.slugify(r.name()), foodRepository::existsBySlug);
        }
        FoodCategory category = categoryRepository.findFirstByNameIgnoreCaseOrderBySortOrder(r.category())
            .orElseGet(() -> createCategory(r.category()));
        return new FoodValues(r.name(), r.nameEn(), slug, category, r.servingAmount(), r.servingUnit(),
            r.gramsPerServing(), r.caloriesPerServing(), r.proteinGPerServing(), r.carbsGPerServing(),
            r.fatGPerServing(), r.dataSource(), r.sourceNote(), r.estimated(), r.visibility());
    }

    /** Cột cũ foods.category_id NOT NULL: tên nhóm chưa có thì thêm nhóm mới (mã ADM_xxxx). */
    private FoodCategory createCategory(String name) {
        short sort = categoryRepository.findFirstByOrderBySortOrderDesc()
            .map(c -> (short) Math.min(c.getSortOrder() + 1, Short.MAX_VALUE)).orElse((short) 1);
        return categoryRepository.saveAndFlush(new FoodCategory(AdminSupport.newCode("ADM_"), name, sort));
    }

    /**
     * Cảnh báo không chặn: |kcal − (4P + 4C + 9F)| / kcal > 15% (công thức seed docs/20 §4); kcal = 0 mà có
     * đạm/bột/béo cũng cảnh báo.
     */
    static List<String> warnings(BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {
        BigDecimal atwater = protein.multiply(BigDecimal.valueOf(4)).add(carbs.multiply(BigDecimal.valueOf(4)))
            .add(fat.multiply(BigDecimal.valueOf(9)));
        boolean inconsistent;
        if (kcal.signum() == 0) {
            inconsistent = atwater.signum() != 0;
        } else {
            BigDecimal deviation = kcal.subtract(atwater).abs().divide(kcal, 6, RoundingMode.HALF_UP);
            inconsistent = deviation.compareTo(ATWATER_TOLERANCE) > 0;
        }
        return inconsistent ? List.of("kcal lệch hơn 15% so với 4×đạm + 4×bột đường + 9×béo "
            + "(" + atwater.stripTrailingZeros().toPlainString() + " kcal); kiểm tra lại số liệu") : List.of();
    }

    private static AdminFoodDetail toDetail(Food f) {
        return new AdminFoodDetail(f.getId(), f.getCode(), f.getName(), f.getNameEn(), f.getSlug(),
            f.getCategoryName(), f.getServingAmount(), f.getServingUnitValue(), f.getGramsPerServing(),
            f.getKcalPerServing(), f.getProteinPerServing(), f.getCarbsPerServing(), f.getFatPerServing(),
            f.getDataSource(), f.getSourceNote(), f.isEstimated(), f.getVisibility(), f.isDeleted(),
            f.getRevision(), warnings(f.getKcalPerServing(), f.getProteinPerServing(), f.getCarbsPerServing(),
                f.getFatPerServing()));
    }

    private static ApiException slugTaken() {
        return new ApiException(HttpStatus.CONFLICT, "FOOD_SLUG_TAKEN", "Slug món ăn đã tồn tại",
            Map.of("slug", "Đã có món cùng slug"));
    }

    private static ApiException notFound() {
        return AdminSupport.notFound("Món ăn không tồn tại");
    }
}
