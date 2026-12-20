package com.viegym.backend.meal;

import com.viegym.backend.media.CatalogMedia;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.food.entity.Food;
import com.viegym.backend.food.repository.FoodRepository;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.health.repository.NutritionTargetRepository;
import com.viegym.backend.meal.dto.MealDtos.AddEntryRequest;
import com.viegym.backend.meal.dto.MealDtos.EntryDetail;
import com.viegym.backend.meal.dto.MealDtos.EntryItem;
import com.viegym.backend.meal.dto.MealDtos.EntryRequest;
import com.viegym.backend.meal.dto.MealDtos.EntryUpdateRequest;
import com.viegym.backend.meal.dto.MealDtos.MacroTotals;
import com.viegym.backend.meal.dto.MealDtos.MealEatenRequest;
import com.viegym.backend.meal.dto.MealDtos.MealPlanResponse;
import com.viegym.backend.meal.dto.MealDtos.MealPlanView;
import com.viegym.backend.meal.dto.MealDtos.MealSection;
import com.viegym.backend.meal.dto.MealDtos.MealWarning;
import com.viegym.backend.meal.dto.MealDtos.Nutrients;
import com.viegym.backend.meal.entity.MealEntry;
import com.viegym.backend.meal.entity.MealPlan;
import com.viegym.backend.meal.entity.MealType;
import com.viegym.backend.meal.repository.MealEntryRepository;
import com.viegym.backend.meal.repository.MealPlanRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Set;
import java.util.EnumSet;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * UC07 — thực đơn trong ngày (docs/23, docs/54). Mọi thao tác ghi khóa hàng users trước (cùng điểm khóa
 * với hồ sơ, giáo án, lịch tập): hai request thêm món đầu ngày chạy tuần tự nên chỉ tạo một
 * thực đơn; UNIQUE (user_id, plan_date) là lớp bảo vệ cuối.
 *
 * <p>API v2 trả {@link MealPlanResponse}. {@link #get(UUID, LocalDate)}
 * giữ dạng cũ ({@link MealPlanView}) cho module AI và dashboard.
 */
@Service
public class MealPlanService {
    /** BR-N07: ghi được ngày quá khứ và tối đa 7 ngày tới (theo múi giờ user). */
    static final int MAX_DAYS_AHEAD = 7;
    /** Chặn payload/lịch sử vô hạn trong một ngày (docs/23 §2). */
    static final int MAX_ENTRIES_PER_DAY = 100;
    static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    static final int MAX_SORT_ORDER = 10;
    static final BigDecimal MAX_MULTIPLIER = new BigDecimal("20");
    static final BigDecimal MIN_GRAM = new BigDecimal("0.1");
    static final BigDecimal MAX_GRAM = new BigDecimal("5000");
    static final String GRAM = "GRAM";

    private final UserRepository userRepository;
    private final MealPlanRepository planRepository;
    private final MealEntryRepository entryRepository;
    private final FoodRepository foodRepository;
    private final NutritionTargetRepository targetRepository;
    private final CatalogMedia media;
    private final Clock clock;

    private Map<UUID, String> foodImages(List<UUID> ids) {
        var images = new HashMap<>(media.foodImages(ids));
        foodRepository.findAllById(ids.stream().filter(id -> !images.containsKey(id)).toList())
            .forEach(f -> images.put(f.getId(), f.getImageUrl()));
        return images;
    }

    public MealPlanService(UserRepository userRepository, MealPlanRepository planRepository,
                           MealEntryRepository entryRepository, FoodRepository foodRepository,
                           NutritionTargetRepository targetRepository, Clock clock, CatalogMedia media) {
        this.media = media;
        this.userRepository = userRepository;
        this.planRepository = planRepository;
        this.entryRepository = entryRepository;
        this.foodRepository = foodRepository;
        this.targetRepository = targetRepository;
        this.clock = clock;
    }

    /** Số lượng đã chuẩn hóa của một mục: hệ số (3 chữ số lẻ) + input gốc nếu nhập gram. */
    record Quantity(BigDecimal multiplier, BigDecimal inputAmount, String inputUnit) {
    }

    /** Một món sẽ thêm vào thực đơn (dùng cho thêm lẻ và áp dụng template). */
    public record PendingEntry(Food food, MealType mealType, int mealSortOrder, BigDecimal multiplier,
                               BigDecimal inputAmount, String inputUnit, String note) {
    }

    // ---------------------------------------------------------------- API v2

    /** Chưa có thực đơn → 200 với bữa rỗng, id null (A1); không tạo dữ liệu khi đọc. */
    @Transactional(readOnly = true)
    public MealPlanResponse getPlan(UUID userId, LocalDate date) {
        User user = userRepository.findById(userId).orElseThrow(MealPlanService::userNotFound);
        return responseFor(user, date == null ? today(user) : date);
    }

    @Transactional
    public MealPlanResponse addEntry(UUID userId, LocalDate date, EntryRequest request) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        checkWritableDate(date, today(user));
        int sortOrder = checkSortOrder(request.mealSortOrder() == null ? 1 : request.mealSortOrder());
        Food food = foodRepository.findById(request.foodId()).filter(Food::isAvailable)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy món ăn"));
        Quantity q = resolveQuantity(request.servingMultiplier(), request.inputAmount(), request.inputUnit(),
            gramsPerServing(food));
        appendEntries(userId, date, List.of(new PendingEntry(food, request.mealType(), sortOrder, q.multiplier(),
            q.inputAmount(), q.inputUnit(), blankToNull(request.note()))));
        return responseFor(user, date);
    }

    /** A5: đổi bữa/số phần/ghi chú, tính lại từ snapshot đã lưu; món đã ẩn vẫn sửa được. */
    @Transactional
    public MealPlanResponse updateEntry(UUID userId, LocalDate date, UUID entryId, EntryUpdateRequest request) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        MealEntry entry = ownedEntry(userId, date, entryId);
        boolean quantityChanged = request.servingMultiplier() != null || request.inputAmount() != null
            || request.inputUnit() != null;
        if (request.mealType() == null && request.mealSortOrder() == null && request.note() == null
            && !quantityChanged) {
            throw invalid("servingMultiplier", "Cần đổi số khẩu phần, bữa hoặc ghi chú");
        }
        Integer sortOrder = request.mealSortOrder() == null ? null : checkSortOrder(request.mealSortOrder());
        Quantity q = null;
        if (quantityChanged) {
            BigDecimal grams = "g".equals(entry.getServingUnit()) && entry.getServingSize() != null
                && entry.getServingSize().signum() > 0 ? entry.getServingSize() : null;
            q = resolveQuantity(request.servingMultiplier(), request.inputAmount(), request.inputUnit(), grams);
        }
        Instant now = now();
        entry.update(request.mealType(), sortOrder, quantityChanged, q == null ? null : q.multiplier(),
            q == null ? null : q.inputAmount(), q == null ? null : q.inputUnit(), request.note(), now);
        entry.getMealPlan().touch(now);
        entryRepository.flush();
        return responseFor(user, date);
    }

    /** A6: xóa mục; thực đơn còn lại kể cả khi hết món (BR-N06). */
    @Transactional
    public MealPlanResponse deleteEntry(UUID userId, LocalDate date, UUID entryId) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        MealEntry entry = ownedEntry(userId, date, entryId);
        entryRepository.delete(entry);
        entry.getMealPlan().touch(now());
        entryRepository.flush();
        return responseFor(user, date);
    }

    /** docs/47 §A2: tích/bỏ tích một món; chỉ hôm nay và ngày đã qua. */
    @Transactional
    public MealPlanResponse setEaten(UUID userId, UUID entryId, boolean eaten) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        MealEntry entry = entryRepository.findOwned(entryId, userId).orElseThrow(MealPlanService::entryNotFound);
        MealPlan plan = entry.getMealPlan();
        checkNotFuture(plan.getPlanDate(), today(user));
        Instant now = now();
        entry.markEaten(eaten, now);
        plan.touch(now);
        entryRepository.flush();
        return responseFor(user, plan.getPlanDate());
    }

    /** Đánh dấu mọi món của một loại bữa (mọi sortOrder); bữa trống → không đổi gì. */
    @Transactional
    public MealPlanResponse setMealEaten(UUID userId, MealEatenRequest request) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        checkNotFuture(request.date(), today(user));
        List<MealEntry> meal = entryRepository.findMeal(userId, request.date(), request.mealType());
        if (!meal.isEmpty()) {
            Instant now = now();
            meal.forEach(e -> e.markEaten(request.eaten(), now));
            meal.get(0).getMealPlan().touch(now);
            entryRepository.flush();
        }
        return responseFor(user, request.date());
    }

    /**
     * Thêm các món đã kiểm tra vào thực đơn ngày (tạo thực đơn + chụp mục tiêu nếu chưa có). Dùng cho thêm lẻ
     * và áp dụng template (MERGE). Người gọi đã khóa hàng users.
     */
    @Transactional
    public MealPlanResponse applyEntries(UUID userId, LocalDate date, List<PendingEntry> items) {
        User user = userRepository.findForUpdate(userId).orElseThrow(MealPlanService::userNotFound);
        checkWritableDate(date, today(user));
        if (!items.isEmpty()) {
            appendEntries(userId, date, items);
        }
        return responseFor(user, date);
    }

    private void appendEntries(UUID userId, LocalDate date, List<PendingEntry> items) {
        Instant now = now();
        MealPlan plan = planFor(userId, date, now);
        if (entryRepository.countByMealPlanId(plan.getId()) + items.size() > MAX_ENTRIES_PER_DAY) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "MEAL_PLAN_LIMIT",
                "Mỗi ngày tối đa " + MAX_ENTRIES_PER_DAY + " món");
        }
        for (PendingEntry p : items) {
            entryRepository.save(new MealEntry(plan, p.food(), p.mealType(), p.mealSortOrder(), p.multiplier(),
                p.inputAmount(), p.inputUnit(), p.note(), now));
        }
        plan.touch(now);
        // Lộ lỗi ràng buộc ngay trong giao dịch: lỗi thì rollback cả thực đơn mới lẫn mục.
        entryRepository.flush();
    }

    private MealEntry ownedEntry(UUID userId, LocalDate date, UUID entryId) {
        MealEntry entry = entryRepository.findOwned(entryId, userId).orElseThrow(MealPlanService::entryNotFound);
        if (!entry.getMealPlan().getPlanDate().equals(date)) {
            throw entryNotFound();
        }
        return entry;
    }

    // ------------------------------------------------------- quy đổi số lượng

    /** Gram/khẩu phần hợp lệ của món (chỉ đơn vị g), null nếu món không có khối lượng phần. */
    static BigDecimal gramsPerServing(Food food) {
        BigDecimal g = food.getGramsPerServing();
        if (g != null && g.signum() > 0) {
            return g;
        }
        return "g".equals(food.getServingUnit()) ? food.getServingSize() : null;
    }

    /**
     * Đúng một trong hai: servingMultiplier hoặc inputAmount + inputUnit=GRAM (docs/54 D2). Gram: 0.1–5000,
     * multiplier = amount / gramsPerServing làm tròn HALF_UP 3 chữ số, phải &gt; 0 và ≤ 20.
     */
    static Quantity resolveQuantity(BigDecimal multiplier, BigDecimal inputAmount, String inputUnit,
                                    BigDecimal gramsPerServing) {
        boolean byGram = inputAmount != null || inputUnit != null;
        if (multiplier != null == byGram) {
            throw invalid("servingMultiplier", "Chỉ nhập một trong hai: số khẩu phần hoặc lượng gram");
        }
        if (!byGram) {
            if (multiplier.signum() <= 0 || multiplier.compareTo(MAX_MULTIPLIER) > 0) {
                throw invalid("servingMultiplier", "Số khẩu phần phải lớn hơn 0 và tối đa 20");
            }
            if (multiplier.stripTrailingZeros().scale() > 3) {
                throw invalid("servingMultiplier", "Số khẩu phần tối đa 3 chữ số thập phân");
            }
            return new Quantity(multiplier.setScale(3, RoundingMode.UNNECESSARY), null, null);
        }
        if (inputAmount == null || inputUnit == null) {
            throw invalid(inputAmount == null ? "inputAmount" : "inputUnit", "Cần nhập cả lượng và đơn vị");
        }
        if (!GRAM.equals(inputUnit)) {
            throw invalid("inputUnit", "Đơn vị nhập chỉ hỗ trợ GRAM");
        }
        if (inputAmount.compareTo(MIN_GRAM) < 0 || inputAmount.compareTo(MAX_GRAM) > 0
            || inputAmount.stripTrailingZeros().scale() > 2) {
            throw invalid("inputAmount", "Lượng gram từ 0,1 đến 5000 (tối đa 2 chữ số thập phân)");
        }
        if (gramsPerServing == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "GRAM_NOT_SUPPORTED",
                "Món này không có khối lượng khẩu phần, vui lòng nhập theo số khẩu phần");
        }
        BigDecimal m = inputAmount.divide(gramsPerServing, 3, RoundingMode.HALF_UP);
        if (m.signum() <= 0 || m.compareTo(MAX_MULTIPLIER) > 0) {
            throw invalid("inputAmount", "Lượng gram quy đổi phải từ 0,001 đến 20 khẩu phần");
        }
        return new Quantity(m, inputAmount.setScale(2, RoundingMode.UNNECESSARY), GRAM);
    }

    static int checkSortOrder(int sortOrder) {
        if (sortOrder < 1 || sortOrder > MAX_SORT_ORDER) {
            throw invalid("mealSortOrder", "Thứ tự bữa từ 1 đến " + MAX_SORT_ORDER);
        }
        return sortOrder;
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    static ApiException invalid(String field, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VALIDATION_ERROR", "Dữ liệu không hợp lệ",
            Map.of(field, message));
    }

    // ------------------------------------------------------- response v2

    private record SectionKey(MealType type, int sortOrder) implements Comparable<SectionKey> {
        @Override
        public int compareTo(SectionKey o) {
            int c = type.compareTo(o.type);
            return c != 0 ? c : Integer.compare(sortOrder, o.sortOrder);
        }
    }

    private MealPlanResponse responseFor(User user, LocalDate day) {
        UUID userId = user.getId();
        MealPlan plan = planRepository.findByUserIdAndPlanDate(userId, day).orElse(null);
        List<MealEntry> entries = plan == null ? List.of() : entryRepository.findByPlan(plan.getId());

        var images = foodImages(entries.stream().map(MealEntry::getFoodId).distinct().toList());

        Map<SectionKey, List<EntryDetail>> grouped = new TreeMap<>();
        Map<SectionKey, MealNutrition> sums = new HashMap<>();
        for (MealType type : MealType.values()) {
            SectionKey k = new SectionKey(type, 1);
            grouped.put(k, new ArrayList<>());
            sums.put(k, MealNutrition.ZERO);
        }
        MealNutrition consumed = MealNutrition.ZERO;
        MealNutrition eaten = MealNutrition.ZERO;
        for (MealEntry e : entries) {
            MealNutrition n = MealNutrition.of(e.getServingMultiplier(), e.getKcalPerServing(),
                e.getProteinPerServing(), e.getCarbsPerServing(), e.getFatPerServing());
            SectionKey key = new SectionKey(e.getMealType(), e.getMealSortOrder());
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(new EntryDetail(e.getId(), e.getFoodId(),
                e.getFoodName(), e.getServingMultiplier(), e.getInputAmount(), e.getInputUnit(), e.getServingSize(),
                e.getServingUnit(), e.getServingDescription(), e.getEatenAt() != null, e.getEatenAt(), e.getNote(),
                n.totals(), e.getDataQuality() != com.viegym.backend.food.entity.DataQuality.SOURCED,
                images.get(e.getFoodId()), e.getCreatedAt()));
            sums.merge(key, n, MealNutrition::plus);
            consumed = consumed.plus(n);
            if (e.getEatenAt() != null) {
                eaten = eaten.plus(n);
            }
        }
        List<MealSection> meals = new ArrayList<>();
        grouped.forEach((k, list) -> meals.add(new MealSection(k.type(), k.sortOrder(),
            sums.getOrDefault(k, MealNutrition.ZERO).totals(), list)));

        MealNutrition target = null;
        String source = "CURRENT";
        Map<String, BigDecimal> snapshot = plan == null ? null : plan.getNutritionTargetSnapshot();
        if (snapshot != null && day.isBefore(today(user)) && snapshot.get("caloriesKcal") != null) {
            target = new MealNutrition(snapshot.get("caloriesKcal"), snapshot.getOrDefault("proteinG", BigDecimal.ZERO),
                snapshot.getOrDefault("carbsG", BigDecimal.ZERO), snapshot.getOrDefault("fatG", BigDecimal.ZERO));
            source = "SNAPSHOT";
        } else {
            NutritionTarget current = targetRepository.findByUserId(userId).orElse(null);
            if (current != null) {
                target = new MealNutrition(current.getCaloriesKcal(), current.getProteinG(), current.getCarbsG(),
                    current.getFatG());
            }
        }
        MacroTotals targetOut = target == null ? null : target.totals();
        MacroTotals remaining = target == null ? null : consumed.remainingOf(target).totals();
        List<MealWarning> warnings = target == null ? List.of() : consumed.warningsAgainst(target);
        return new MealPlanResponse(plan == null ? null : plan.getId(), day, source, targetOut, consumed.totals(),
            eaten.totals(), remaining, warnings, entries.size(), meals);
    }

    // ------------------------------------------------- dạng cũ (AI, dashboard)

    /** Chưa có thực đơn → 200 với bữa rỗng, tổng 0 (A1); không tạo dữ liệu khi đọc. */
    @Transactional(readOnly = true)
    public MealPlanView get(UUID userId, LocalDate date) {
        User user = userRepository.findById(userId).orElseThrow(MealPlanService::userNotFound);
        LocalDate day = date == null ? today(user) : date;
        List<MealEntry> entries = planRepository.findByUserIdAndPlanDate(userId, day)
            .map(plan -> entryRepository.findByPlan(plan.getId()))
            .orElse(List.of());
        return view(userId, day, entries);
    }

    public record PlannedNutrition(MealNutrition total, Set<MealType> meals) {}

    @Transactional(readOnly = true)
    public PlannedNutrition plannedNutrition(UUID userId, LocalDate day) {
        List<MealEntry> entries = planRepository.findByUserIdAndPlanDate(userId, day)
            .map(plan -> entryRepository.findByPlan(plan.getId())).orElse(List.of());
        Set<MealType> meals = EnumSet.noneOf(MealType.class);
        MealNutrition total = MealNutrition.ZERO;
        for (MealEntry e : entries) {
            meals.add(e.getMealType());
            total = total.plus(MealNutrition.of(e.getServingMultiplier(), e.getKcalPerServing(),
                e.getProteinPerServing(), e.getCarbsPerServing(), e.getFatPerServing()));
        }
        return new PlannedNutrition(total, meals);
    }

    /** Một gợi ý AI được ghi trọn gói. Món bị ẩn sau khi gợi ý được tạo phải báo FOOD_INACTIVE. */
    @Transactional
    public MealPlanResponse applySuggestion(UUID userId, LocalDate date, List<AddEntryRequest> entries) {
        List<PendingEntry> pending = new ArrayList<>();
        for (AddEntryRequest entry : entries) {
            Food food = foodRepository.findById(entry.foodId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy món ăn"));
            if (!food.isAvailable()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FOOD_INACTIVE",
                    "Món này không còn sử dụng được, vui lòng chọn món khác", Map.of("foodId", food.getName()));
            }
            Quantity q = resolveQuantity(entry.servings(), null, null, null);
            pending.add(new PendingEntry(food, entry.mealType(), 1, q.multiplier(), null, null, null));
        }
        return applyEntries(userId, date, pending);
    }

    private MealPlanView view(UUID userId, LocalDate date, List<MealEntry> entries) {
        Map<MealType, List<EntryItem>> meals = new EnumMap<>(MealType.class);
        Map<MealType, MealNutrition> sums = new EnumMap<>(MealType.class);
        for (MealType type : MealType.values()) {
            meals.put(type, new ArrayList<>());
            sums.put(type, MealNutrition.ZERO);
        }
        MealNutrition total = MealNutrition.ZERO;
        MealNutrition eatenTotal = MealNutrition.ZERO;
        var images = foodImages(entries.stream().map(MealEntry::getFoodId).distinct().toList());
        for (MealEntry e : entries) {
            MealNutrition n = MealNutrition.of(e.getServingMultiplier(), e.getKcalPerServing(),
                e.getProteinPerServing(), e.getCarbsPerServing(), e.getFatPerServing());
            Nutrients r = n.rounded();
            meals.get(e.getMealType()).add(new EntryItem(e.getId(), e.getFoodId(), e.getFoodName(), e.getMealType(),
                e.getServingDescription(), e.getServingSize(), e.getServingUnit(), e.getServingMultiplier(),
                e.getKcalPerServing(), e.getProteinPerServing(), e.getCarbsPerServing(), e.getFatPerServing(),
                r.kcal(), r.proteinG(), r.carbsG(), r.fatG(), e.getDataQuality(), e.getCreatedAt(),
                e.getEatenAt() != null, e.getEatenAt(), images.get(e.getFoodId())));
            if (e.getEatenAt() != null) {
                eatenTotal = eatenTotal.plus(n);
            }
            sums.merge(e.getMealType(), n, MealNutrition::plus);
            total = total.plus(n);
        }
        Map<MealType, Nutrients> mealTotals = new EnumMap<>(MealType.class);
        sums.forEach((type, sum) -> mealTotals.put(type, sum.rounded()));

        NutritionTarget target = targetRepository.findByUserId(userId).orElse(null);
        Nutrients targets = null;
        Nutrients remaining = null;
        Nutrients eatenRemaining = null;
        Instant calculatedAt = null;
        if (target != null) {
            MealNutrition t = new MealNutrition(target.getCaloriesKcal(), target.getProteinG(), target.getCarbsG(),
                target.getFatG());
            targets = t.rounded();
            remaining = total.remainingOf(t).rounded();
            eatenRemaining = eatenTotal.remainingOf(t).rounded();
            calculatedAt = target.getEffectiveFrom();
        }
        return new MealPlanView(date, entries.size(), meals, mealTotals, total.rounded(), targets, remaining,
            calculatedAt, eatenTotal.rounded(), eatenRemaining);
    }

    // ------------------------------------------------------------ tiện ích

    private MealPlan planFor(UUID userId, LocalDate date, Instant now) {
        return planRepository.findByUserIdAndPlanDate(userId, date)
            .orElseGet(() -> planRepository.save(new MealPlan(userId, date, targetSnapshot(userId), now)));
    }

    /** Mục tiêu hiện tại chụp vào thực đơn mới; null nếu user chưa có mục tiêu. */
    private Map<String, BigDecimal> targetSnapshot(UUID userId) {
        NutritionTarget t = targetRepository.findByUserId(userId).orElse(null);
        if (t == null) {
            return null;
        }
        Map<String, BigDecimal> snapshot = new LinkedHashMap<>();
        snapshot.put("caloriesKcal", t.getCaloriesKcal());
        snapshot.put("proteinG", t.getProteinG());
        snapshot.put("carbsG", t.getCarbsG());
        snapshot.put("fatG", t.getFatG());
        return snapshot;
    }

    private static void checkNotFuture(LocalDate planDate, LocalDate today) {
        if (planDate.isAfter(today)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "MEAL_DATE_IN_FUTURE",
                "Chỉ đánh dấu đã ăn cho hôm nay hoặc ngày đã qua");
        }
    }

    static void checkWritableDate(LocalDate date, LocalDate today) {
        if (date.isBefore(MIN_DATE)) {
            throw ApiException.validation("date", "Ngày không hợp lệ");
        }
        if (date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw ApiException.validation("date", "Chỉ lập thực đơn tối đa " + MAX_DAYS_AHEAD + " ngày tới");
        }
    }

    LocalDate today(User user) {
        return LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException entryNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy món trong thực đơn");
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }
}
