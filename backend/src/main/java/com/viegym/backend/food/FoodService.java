package com.viegym.backend.food;

import com.viegym.backend.catalog.CatalogParams;
import com.viegym.backend.catalog.FavoriteFood;
import com.viegym.backend.catalog.FavoriteFoodRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.SearchText;
import com.viegym.backend.food.dto.FoodDtos.FoodDetail;
import com.viegym.backend.food.dto.FoodDtos.FoodFilters;
import com.viegym.backend.food.dto.FoodDtos.FoodSummary;
import com.viegym.backend.food.dto.FoodDtos.Nutrition;
import com.viegym.backend.food.dto.FoodDtos.Option;
import com.viegym.backend.food.dto.FoodDtos.Serving;
import com.viegym.backend.food.entity.Food;
import com.viegym.backend.food.entity.FoodCategory;
import com.viegym.backend.food.entity.FoodRegion;
import com.viegym.backend.food.repository.FoodCategoryRepository;
import com.viegym.backend.food.repository.FoodRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tra cứu món ăn (docs/50 §4, docs/20). Chỉ món PUBLIC, bật, chưa xóa mềm; món ẩn trả 404 FOOD_NOT_FOUND.
 * Yêu thích của cả trang nạp bằng một truy vấn.
 */
@Service
public class FoodService {
    static final int MAX_PAGE_SIZE = CatalogParams.MAX_PAGE_SIZE;

    private final FoodRepository foodRepository;
    private final FoodCategoryRepository categoryRepository;
    private final FavoriteFoodRepository favorites;
    private final com.viegym.backend.media.CatalogMedia media;

    public FoodService(FoodRepository foodRepository, FoodCategoryRepository categoryRepository,
                       FavoriteFoodRepository favorites, com.viegym.backend.media.CatalogMedia media) {
        this.media = media;
        this.foodRepository = foodRepository;
        this.categoryRepository = categoryRepository;
        this.favorites = favorites;
    }

    /** {@code category}: tên nhóm hoặc mã cũ; không khớp nhóm nào → 400. {@code keyword} là alias cũ của q. */
    @Transactional(readOnly = true)
    public PageResponse<FoodSummary> search(UUID userId, String q, String keyword, String category, FoodRegion region,
                                            String sort, int page, int size) {
        CatalogParams.checkPage(page, size);
        String normalized = CatalogParams.searchText(q, keyword);
        Sort.Direction direction = CatalogParams.nameSortDirection(sort);
        CategoryFilter categoryFilter = resolveCategory(category);
        var spec = matching(normalized, categoryFilter, region, null, direction == null ? Sort.Direction.ASC : direction);
        return toPage(foodRepository.findAll(spec, PageRequest.of(page, size)), userId);
    }

    @Transactional(readOnly = true)
    public PageResponse<FoodSummary> favorites(UUID userId, String q, int page, int size) {
        CatalogParams.checkPage(page, size);
        var spec = matching(CatalogParams.searchText(q, null), null, null, userId, Sort.Direction.ASC);
        return toPage(foodRepository.findAll(spec, PageRequest.of(page, size)), userId);
    }

    @Transactional(readOnly = true)
    public FoodDetail get(UUID userId, UUID id) {
        Food f = visible(id);
        var files = media.page("FOOD", List.of(id), false).getOrDefault(id, List.of());
        boolean favorite = !favorites.findFavoriteIds(userId, List.of(id)).isEmpty();
        return new FoodDetail(f.getId(), f.getName(), f.getNameEn(), f.getCategoryName(), serving(f), nutrition(f),
            f.getDataSource(), f.getSourceNote(), f.isEstimated(), favorite, List.copyOf(files), f.getCode(), legacyCategory(f),
            region(f), f.getServingDescription(), f.getServingSize(), f.getServingUnit(), f.getKcalPerServing(),
            f.getProteinPerServing(), f.getCarbsPerServing(), f.getFatPerServing(), f.getDataQuality(),
            f.getSource(), f.getSourceUrl(), com.viegym.backend.media.CatalogMedia.image(files, f.getImageUrl()), f.getRevision());
    }

    @Transactional(readOnly = true)
    public List<Option> categories() {
        return foodRepository.categoriesWithActiveFoods().stream()
            .map(c -> new Option(c.getCode(), c.getName())).toList();
    }

    @Transactional(readOnly = true)
    public FoodFilters filters() {
        List<Option> regions = Arrays.stream(FoodRegion.values()).map(r -> new Option(r.name(), r.label())).toList();
        return new FoodFilters(categories(), regions);
    }

    @Transactional
    public void addFavorite(UUID userId, UUID foodId) {
        visible(foodId);
        favorites.insertIgnore(userId, foodId);
    }

    @Transactional
    public void removeFavorite(UUID userId, UUID foodId) {
        favorites.remove(userId, foodId);
    }

    private Food visible(UUID id) {
        return foodRepository.findWithCategory(id).filter(Food::isAvailable).orElseThrow(() -> new ApiException(
            HttpStatus.NOT_FOUND, "FOOD_NOT_FOUND", "Món ăn không tồn tại hoặc đã ngừng hiển thị"));
    }

    /** Khớp nhóm theo mã cũ hoặc tên (không phân biệt hoa thường); không nhóm nào → 400. */
    private CategoryFilter resolveCategory(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        FoodCategory byCode = categoryRepository.findByCode(v).orElse(null);
        if (byCode != null) {
            return new CategoryFilter(byCode, byCode.getName());
        }
        if (!foodRepository.existsByCategoryNameIgnoreCase(v)) {
            throw ApiException.validation("category", "Danh mục không hợp lệ");
        }
        return new CategoryFilter(null, v);
    }

    private record CategoryFilter(FoodCategory entity, String name) {
    }

    /** Điều kiện hiển thị luôn có, client không bỏ được. */
    private static Specification<Food> matching(String normalizedKeyword, CategoryFilter category, FoodRegion region,
                                                UUID favoriteOfUser, Sort.Direction direction) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isTrue(root.get("active")));
            predicates.add(cb.equal(root.get("visibility"), "PUBLIC"));
            predicates.add(cb.isNull(root.get("deletedAt")));
            if (!normalizedKeyword.isEmpty()) {
                String pattern = "%" + SearchText.escapeLike(normalizedKeyword) + "%";
                predicates.add(cb.like(root.get("nameSearch"), pattern, SearchText.LIKE_ESCAPE));
            }
            if (category != null) {
                Predicate byName = cb.equal(cb.lower(root.get("categoryName")), category.name().toLowerCase(Locale.ROOT));
                predicates.add(category.entity() == null ? byName
                    : cb.or(cb.equal(root.get("category"), category.entity()), byName));
            }
            if (region != null) {
                predicates.add(cb.equal(root.get("region"), region));
            }
            if (favoriteOfUser != null) {
                Subquery<Integer> sq = query.subquery(Integer.class);
                Root<FavoriteFood> fav = sq.from(FavoriteFood.class);
                predicates.add(cb.exists(sq.select(cb.literal(1)).where(
                    cb.equal(fav.get("id").get("foodId"), root.get("id")),
                    cb.equal(fav.get("id").get("userId"), favoriteOfUser))));
            }
            if (!Long.class.equals(query.getResultType()) && !long.class.equals(query.getResultType())) {
                // search_name không duy nhất; thêm id để thứ tự ổn định giữa các trang.
                query.orderBy(direction == Sort.Direction.DESC ? cb.desc(root.get("nameSearch"))
                    : cb.asc(root.get("nameSearch")), cb.asc(root.get("id")));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private PageResponse<FoodSummary> toPage(Page<Food> page, UUID userId) {
        Set<UUID> favorite = page.isEmpty() ? Set.of() : new HashSet<>(favorites.findFavoriteIds(userId,
            page.getContent().stream().map(Food::getId).toList()));
        var byOwner = media.page("FOOD", page.getContent().stream().map(Food::getId).toList(), false);
        return PageResponse.of(page, f -> toSummary(f, favorite.contains(f.getId()), byOwner.getOrDefault(f.getId(),List.of())));
    }

    private FoodSummary toSummary(Food f, boolean favorite, List<com.viegym.backend.media.CatalogMedia.Item> files) {
        return new FoodSummary(f.getId(), f.getName(), f.getCategoryName(), serving(f), nutrition(f), f.isEstimated(),
            favorite, List.copyOf(files), f.getCode(), legacyCategory(f), region(f), f.getServingDescription(),
            f.getServingSize(), f.getServingUnit(), f.getKcalPerServing(), f.getProteinPerServing(),
            f.getCarbsPerServing(), f.getFatPerServing(), f.getDataQuality(),
            com.viegym.backend.media.CatalogMedia.image(files, f.getImageUrl()));
    }

    private static Serving serving(Food f) {
        return new Serving(f.getServingAmount(), f.getServingUnitValue(), f.getGramsPerServing());
    }

    private static Nutrition nutrition(Food f) {
        return new Nutrition(f.getKcalPerServing(), f.getProteinPerServing(), f.getCarbsPerServing(),
            f.getFatPerServing());
    }

    private static Option legacyCategory(Food f) {
        return new Option(f.getCategory().getCode(), f.getCategory().getName());
    }

    private static Option region(Food f) {
        return f.getRegion() == null ? null : new Option(f.getRegion().name(), f.getRegion().label());
    }
}
