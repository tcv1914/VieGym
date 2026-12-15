package com.viegym.backend.meal;

import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.food.entity.Food;
import com.viegym.backend.food.repository.FoodRepository;
import com.viegym.backend.meal.MealPlanService.PendingEntry;
import com.viegym.backend.meal.MealPlanService.Quantity;
import com.viegym.backend.meal.dto.MealDtos.MealPlanResponse;
import com.viegym.backend.meal.dto.MealTemplateDtos.ApplyRequest;
import com.viegym.backend.meal.dto.MealTemplateDtos.ApplyResult;
import com.viegym.backend.meal.dto.MealTemplateDtos.BlockedItem;
import com.viegym.backend.meal.dto.MealTemplateDtos.ItemRequest;
import com.viegym.backend.meal.dto.MealTemplateDtos.ItemView;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateList;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateRequest;
import com.viegym.backend.meal.dto.MealTemplateDtos.TemplateView;
import com.viegym.backend.meal.entity.MealEntry;
import com.viegym.backend.meal.entity.MealPlan;
import com.viegym.backend.meal.entity.MealTemplate;
import com.viegym.backend.meal.entity.MealTemplateItem;
import com.viegym.backend.meal.repository.MealEntryRepository;
import com.viegym.backend.meal.repository.MealPlanRepository;
import com.viegym.backend.meal.repository.MealTemplateItemRepository;
import com.viegym.backend.meal.repository.MealTemplateRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Meal template (docs/54 D7): mẫu thuộc user; áp dụng MERGE thêm món vào thực đơn, món ẩn trả trong blockedItems. */
@Service
public class MealTemplateService {
    static final int MAX_TEMPLATES_PER_USER = 50;
    static final int MAX_ITEMS = 50;
    static final String MODE_MERGE = "MERGE";

    private final UserRepository userRepository;
    private final MealTemplateRepository templateRepository;
    private final MealTemplateItemRepository itemRepository;
    private final FoodRepository foodRepository;
    private final MealPlanRepository planRepository;
    private final MealEntryRepository entryRepository;
    private final MealPlanService mealPlanService;
    private final Clock clock;

    public MealTemplateService(UserRepository userRepository, MealTemplateRepository templateRepository,
                               MealTemplateItemRepository itemRepository, FoodRepository foodRepository,
                               MealPlanRepository planRepository, MealEntryRepository entryRepository,
                               MealPlanService mealPlanService, Clock clock) {
        this.userRepository = userRepository;
        this.templateRepository = templateRepository;
        this.itemRepository = itemRepository;
        this.foodRepository = foodRepository;
        this.planRepository = planRepository;
        this.entryRepository = entryRepository;
        this.mealPlanService = mealPlanService;
        this.clock = clock;
    }

    /** Món đã kiểm tra, sẵn sàng lưu vào mẫu. */
    private record Spec(UUID foodId, com.viegym.backend.meal.entity.MealType mealType, int sortOrder,
                        BigDecimal multiplier, BigDecimal inputAmount, String inputUnit, String note) {
    }

    @Transactional(readOnly = true)
    public TemplateList list(UUID userId) {
        List<MealTemplate> templates = templateRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
        Map<UUID, List<MealTemplateItem>> items = templates.isEmpty() ? Map.of()
            : itemRepository.findByTemplateIdInOrderByPositionAsc(templates.stream().map(MealTemplate::getId).toList())
                .stream().collect(Collectors.groupingBy(MealTemplateItem::getTemplateId));
        Map<UUID, Food> foods = foodsOf(items.values().stream().flatMap(List::stream).toList());
        return new TemplateList(templates.stream()
            .map(t -> view(t, items.getOrDefault(t.getId(), List.of()), foods)).toList());
    }

    @Transactional(readOnly = true)
    public TemplateView get(UUID userId, UUID id) {
        MealTemplate t = owned(userId, id);
        List<MealTemplateItem> items = itemRepository.findByTemplateIdOrderByPositionAsc(t.getId());
        return view(t, items, foodsOf(items));
    }

    @Transactional
    public TemplateView create(UUID userId, TemplateRequest request) {
        userRepository.findForUpdate(userId).orElseThrow(MealTemplateService::userNotFound);
        String name = requireName(request.name());
        if (request.items() != null == (request.sourceMealPlanId() != null)) {
            throw MealPlanService.invalid("items", "Chỉ nhập một trong hai: danh sách món hoặc sourceMealPlanId");
        }
        if (templateRepository.countByUserId(userId) >= MAX_TEMPLATES_PER_USER) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "MEAL_TEMPLATE_LIMIT",
                "Tối đa " + MAX_TEMPLATES_PER_USER + " mẫu thực đơn");
        }
        List<Spec> specs = request.items() != null ? specsOf(request.items()) : specsOfPlan(userId,
            request.sourceMealPlanId());
        checkItemCount(specs.size());
        Instant now = now();
        MealTemplate t = templateRepository.save(new MealTemplate(userId, name, now));
        saveItems(t.getId(), specs);
        return get(userId, t.getId());
    }

    /** PUT: đổi tên và/hoặc thay toàn bộ món. */
    @Transactional
    public TemplateView update(UUID userId, UUID id, TemplateRequest request) {
        userRepository.findForUpdate(userId).orElseThrow(MealTemplateService::userNotFound);
        MealTemplate t = owned(userId, id);
        if (request.name() == null && request.items() == null) {
            throw MealPlanService.invalid("name", "Cần đổi tên hoặc danh sách món");
        }
        List<Spec> specs = request.items() == null ? null : specsOf(request.items());
        if (specs != null) {
            checkItemCount(specs.size());
        }
        if (request.name() != null) {
            t.rename(requireName(request.name()), now());
        } else {
            t.rename(t.getName(), now());
        }
        if (specs != null) {
            itemRepository.deleteByTemplateId(t.getId());
            itemRepository.flush();
            saveItems(t.getId(), specs);
        }
        templateRepository.flush();
        return get(userId, id);
    }

    /** Xóa mẫu, không đụng thực đơn nguồn; mẫu của người khác → 404. */
    @Transactional
    public void delete(UUID userId, UUID id) {
        userRepository.findForUpdate(userId).orElseThrow(MealTemplateService::userNotFound);
        MealTemplate t = owned(userId, id);
        itemRepository.deleteByTemplateId(t.getId());
        templateRepository.delete(t);
        templateRepository.flush();
    }

    @Transactional
    public ApplyResult apply(UUID userId, UUID id, ApplyRequest request) {
        userRepository.findForUpdate(userId).orElseThrow(MealTemplateService::userNotFound);
        String mode = request.mode() == null ? MODE_MERGE : request.mode();
        if (!MODE_MERGE.equals(mode)) {
            throw MealPlanService.invalid("mode", "Chỉ hỗ trợ mode MERGE");
        }
        MealTemplate t = owned(userId, id);
        List<MealTemplateItem> items = itemRepository.findByTemplateIdOrderByPositionAsc(t.getId());
        Map<UUID, Food> foods = foodsOf(items);
        List<PendingEntry> pending = new ArrayList<>();
        List<BlockedItem> blocked = new ArrayList<>();
        for (MealTemplateItem item : items) {
            Food food = foods.get(item.getFoodId());
            if (food == null || !food.isAvailable()) {
                blocked.add(new BlockedItem(item.getId(), item.getFoodId(), food == null ? null : food.getName(),
                    "FOOD_UNAVAILABLE"));
            } else {
                // Mẫu theo gram giữ lượng đã nhập, quy đổi lại bằng khẩu phần hiện hành.
                BigDecimal grams = MealPlanService.gramsPerServing(food);
                if (item.getInputAmount() != null && grams == null) {
                    blocked.add(new BlockedItem(item.getId(), item.getFoodId(), food.getName(), "GRAM_NOT_SUPPORTED"));
                    continue;
                }
                Quantity q = MealPlanService.resolveQuantity(
                    item.getInputAmount() == null ? item.getServingMultiplier() : null,
                    item.getInputAmount(), item.getInputUnit(), grams);
                pending.add(new PendingEntry(food, item.getMealType(), item.getMealSortOrder(),
                    q.multiplier(), q.inputAmount(), q.inputUnit(), item.getNote()));
            }
        }
        MealPlanResponse plan = mealPlanService.applyEntries(userId, request.targetDate(), pending);
        return new ApplyResult(mode, request.targetDate(), pending.size(), blocked, plan);
    }

    // ------------------------------------------------------------------

    private List<Spec> specsOf(List<ItemRequest> requests) {
        List<Spec> specs = new ArrayList<>();
        for (ItemRequest r : requests) {
            int sort = MealPlanService.checkSortOrder(r.mealSortOrder() == null ? 1 : r.mealSortOrder());
            Food food = foodRepository.findById(r.foodId()).filter(Food::isAvailable)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy món ăn"));
            Quantity q = MealPlanService.resolveQuantity(r.servingMultiplier(), r.inputAmount(), r.inputUnit(),
                MealPlanService.gramsPerServing(food));
            specs.add(new Spec(food.getId(), r.mealType(), sort, q.multiplier(), q.inputAmount(), q.inputUnit(),
                MealPlanService.blankToNull(r.note())));
        }
        return specs;
    }

    private List<Spec> specsOfPlan(UUID userId, UUID planId) {
        MealPlan plan = planRepository.findById(planId).filter(p -> p.getUserId().equals(userId))
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy thực đơn"));
        List<Spec> specs = new ArrayList<>();
        for (MealEntry e : entryRepository.findByPlan(plan.getId())) {
            specs.add(new Spec(e.getFoodId(), e.getMealType(), e.getMealSortOrder(), e.getServingMultiplier(),
                e.getInputAmount(), e.getInputUnit(), e.getNote()));
        }
        return specs;
    }

    private void saveItems(UUID templateId, List<Spec> specs) {
        int position = 0;
        for (Spec s : specs) {
            itemRepository.save(new MealTemplateItem(templateId, s.foodId(), s.mealType(), s.sortOrder(), position++,
                s.multiplier(), s.inputAmount(), s.inputUnit(), s.note()));
        }
        itemRepository.flush();
    }

    private static void checkItemCount(int count) {
        if (count < 1 || count > MAX_ITEMS) {
            throw MealPlanService.invalid("items", "Mẫu có từ 1 đến " + MAX_ITEMS + " món");
        }
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw MealPlanService.invalid("name", "Vui lòng nhập tên mẫu");
        }
        return name.strip();
    }

    private MealTemplate owned(UUID userId, UUID id) {
        return templateRepository.findByIdAndUserId(id, userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy mẫu thực đơn"));
    }

    private Map<UUID, Food> foodsOf(List<MealTemplateItem> items) {
        Map<UUID, Food> foods = new HashMap<>();
        foodRepository.findAllById(items.stream().map(MealTemplateItem::getFoodId).distinct().toList())
            .forEach(f -> foods.put(f.getId(), f));
        return foods;
    }

    private static TemplateView view(MealTemplate t, List<MealTemplateItem> items, Map<UUID, Food> foods) {
        List<ItemView> views = items.stream().map(i -> {
            Food f = foods.get(i.getFoodId());
            return new ItemView(i.getId(), i.getFoodId(), f == null ? null : f.getName(), i.getMealType(),
                i.getMealSortOrder(), i.getServingMultiplier(), i.getInputAmount(), i.getInputUnit(), i.getNote(),
                f != null && f.isAvailable());
        }).toList();
        return new TemplateView(t.getId(), t.getName(), views.size(), views, t.getCreatedAt(), t.getUpdatedAt());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }
}
