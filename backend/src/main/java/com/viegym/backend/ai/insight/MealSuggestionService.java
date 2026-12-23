package com.viegym.backend.ai.insight;

import com.viegym.backend.media.CatalogMedia;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.meal.MealPlanService.PlannedNutrition;

import com.viegym.backend.ai.AiProperties;
import com.viegym.backend.ai.insight.AiInsightStore.Row;
import com.viegym.backend.ai.insight.InsightDataLoader.Basics;
import com.viegym.backend.ai.insight.InsightDtos.Domain;
import com.viegym.backend.ai.insight.InsightDtos.Kind;
import com.viegym.backend.ai.insight.InsightDtos.Macros;
import com.viegym.backend.ai.insight.InsightDtos.MealSuggestion;
import com.viegym.backend.ai.insight.InsightDtos.MealSuggestionRequest;
import com.viegym.backend.ai.insight.InsightDtos.SuggestedFood;
import com.viegym.backend.ai.insight.InsightDtos.SuggestedMeal;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.catalog.CatalogDtos.Preferences;
import com.viegym.backend.catalog.PreferenceService;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.exercise.SearchText;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.meal.MealNutrition;
import com.viegym.backend.meal.MealPlanService;
import com.viegym.backend.ai.consent.AiConsentService;
import com.viegym.backend.meal.dto.MealDtos.AddEntryRequest;
import com.viegym.backend.meal.dto.MealDtos.MealPlanResponse;
import com.viegym.backend.meal.entity.MealType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * AI gợi ý thực đơn một ngày hoặc một bữa (docs/45 §4, §5). Món ứng viên lọc trước (bỏ món "không ăn", chia
 * bữa chính/bữa phụ, lấy mẫu theo năng lượng và tỷ lệ dưỡng chất), AI chọn mã món, backend tính tổng và chỉnh
 * khẩu phần theo mục tiêu cá nhân. Áp dụng qua MealPlanService.applySuggestion trong một giao dịch.
 */
@Service
public class MealSuggestionService {
    static final int MAX_DAYS_AHEAD = 7;
    static final int MAIN_CANDIDATES = 45;
    static final int SNACK_CANDIDATES = 15;
    static final int MAX_ITEMS_PER_MEAL = 4;
    static final BigDecimal MIN_SERVINGS = new BigDecimal("0.5");
    static final BigDecimal MAX_SERVINGS = new BigDecimal("3");
    static final BigDecimal STEP = new BigDecimal("0.5");

    /** Danh mục bữa phụ (bánh, trái cây, sữa, chè, giải khát); còn lại là bữa chính (§5). */
    static final Set<String> SNACK_CATEGORIES = Set.of("CHE_CARAMEN_KEM", "CAC_MON_BANH_KEO",
        "CAC_MON_TRUNG_SUA_VA_CHE_PHAM", "CAC_LOAI_TRAI_CAY", "CHE_CAC_LOAI_GIAI_KHAT", "GIAI_KHAT", "CAC_LOAI_BANH");

    /**
     * Từ khóa "không ăn" phổ biến (khóa không dấu) mở rộng thành tên cụ thể, có dấu. Người dùng gõ có dấu thì so
     * khớp có dấu ("bò" không loại "bơ", "lợn" không loại "lớn"); gõ không dấu thì so khớp không dấu.
     */
    private static final Map<String, List<String>> AVOID_SYNONYMS = Map.of(
        "hai san", List.of("hải sản", "tôm", "cua", "mực", "ốc", "ngao", "sò", "hến", "ghẹ", "bạch tuộc", "cá hồi",
            "cá ngừ", "cá thu", "tu hài", "sứa biển"),
        "thit heo", List.of("thịt heo", "thịt lợn", "heo", "lợn"),
        "thit lon", List.of("thịt heo", "thịt lợn", "heo", "lợn"),
        "thit bo", List.of("thịt bò", "bò"));
    private static final Set<String> AVOID_CATEGORIES_SEAFOOD = Set.of("NGAO_OC");
    private static final Pattern AVOID_SPLIT = Pattern.compile("[,;/\\n]+|\\s+(?:và|hoặc|va|hoac)\\s+");

    private final AiProperties properties;
    private final AiConsentService consent;
    private final InsightDataLoader loader;
    private final AiInsightStore store;
    private final AiQuota quota;
    private final StructuredGenerator generator;
    private final InsightJson json;
    private final InsightService insightService;
    private final MealPlanService mealPlanService;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final CatalogMedia media;
    private final PreferenceService preferenceService;
    private final Clock clock;

    public MealSuggestionService(AiProperties properties, InsightDataLoader loader, AiInsightStore store,
                                 AiQuota quota, StructuredGenerator generator, InsightJson json,
                                 InsightService insightService, MealPlanService mealPlanService,
                                 UserRepository userRepository, JdbcTemplate jdbc,
                                 PlatformTransactionManager transactionManager, Clock clock, AiConsentService consent,
                                 CatalogMedia media, PreferenceService preferenceService) {
        this.preferenceService = preferenceService;
        this.media = media;
        this.consent = consent;
        this.properties = properties;
        this.loader = loader;
        this.store = store;
        this.quota = quota;
        this.generator = generator;
        this.json = json;
        this.insightService = insightService;
        this.mealPlanService = mealPlanService;
        this.userRepository = userRepository;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    enum Group { MAIN, SNACK }

    public record FoodRow(UUID id, String name, String nameSearch, String categoryCode, String serving, BigDecimal kcal,
                   BigDecimal protein, BigDecimal carbs, BigDecimal fat, String imageUrl) {
        Group group() {
            return SNACK_CATEGORIES.contains(categoryCode) ? Group.SNACK : Group.MAIN;
        }
    }

    public record Candidate(String code, FoodRow food) {
    }

    public record CandidateCtx(String code, String name, String group, String serving, BigDecimal kcal, BigDecimal proteinG,
                        BigDecimal carbsG, BigDecimal fatG) {
    }

    public record MealTargetCtx(String mealType, BigDecimal kcal, BigDecimal proteinG,
                                BigDecimal carbsG, BigDecimal fatG) {
    }

    public record MealContext(LocalDate today, LocalDate date, InsightDataLoader.ProfileCtx profile,
                       InsightDataLoader.TargetsCtx dailyTargets, List<MealTargetCtx> mealTargets, String avoid,
                       List<CandidateCtx> candidates) {
    }

    /** Một món AI chọn, servings đã làm tròn 0,5. */
    public record Pick(MealType mealType, Candidate candidate, BigDecimal servings) {
        Pick withServings(BigDecimal s) {
            return new Pick(mealType, candidate, s);
        }
    }

    public record Draft(String rationale, List<Pick> picks) {
    }

    public MealSuggestion suggest(UUID userId, MealSuggestionRequest request) {
        int mealsPerDay = request.mealsPerDay() == null ? 3 : request.mealsPerDay();
        if (mealsPerDay != 3 && mealsPerDay != 4) {
            throw ApiException.validation("mealsPerDay", "Số bữa mỗi ngày chỉ nhận 3 hoặc 4");
        }
        Basics basics = loader.basics(userId);
        LocalDate today = basics.today();
        MealSuggestion replay = replay(userId, request.clientRequestId(), today);
        if (replay != null) {
            return withImages(replay);
        }
        LocalDate date = request.date() == null ? today : request.date();
        if (date.isBefore(today) || date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw ApiException.validation("date", "Chỉ gợi ý thực đơn từ hôm nay đến " + MAX_DAYS_AHEAD + " ngày tới");
        }
        NutritionTarget target = basics.target();
        if (target == null) {
            throw InsightErrors.profileRequired();
        }
        List<MealType> mealTypes = mealTypes(request.mealTypes(), mealsPerDay);
        if (!properties.enabled()) {
            throw InsightErrors.disabled();
        }
        int left = insightService.suggestionsLeft(userId, Domain.NUTRITION, today);
        if (left == 0) {
            throw InsightErrors.suggestionLimit();
        }
        int aiLeft = quota.require(basics.user(), now());

        boolean fourMeals = mealsPerDay == 4 || mealTypes.contains(MealType.SNACK);
        Map<MealType, BigDecimal> shares = new EnumMap<>(MealType.class);
        for (MealType t : mealTypes) {
            shares.put(t, share(t, fourMeals));
        }
        BigDecimal shareSum = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        MealNutrition daily = new MealNutrition(target.getCaloriesKcal(), target.getProteinG(), target.getCarbsG(),
            target.getFatG());
        FitnessGoal objective = FitnessGoal.valueOf(basics.profile().goal());
        MealNutrition goal = budget(daily, mealTypes, fourMeals, mealPlanService.plannedNutrition(userId, date));
        if (goal.kcal().signum() == 0) throw budgetError();

        String avoid = avoidList(preferenceService.get(userId), request.avoid());
        List<FoodRow> foods = avoidFilter(loadFoods(), avoid).stream()
            .filter(f -> allowed(portion(f, MIN_SERVINGS), goal, objective)).toList();
        List<Candidate> candidates = candidates(foods, mealTypes, shares, goal, ThreadLocalRandom.current());
        if (candidates.isEmpty()) throw budgetError();
        Map<String, Candidate> byCode = candidates.stream()
            .collect(Collectors.toMap(Candidate::code, c -> c, (a, b) -> a, LinkedHashMap::new));

        List<MealTargetCtx> mealTargets = mealTypes.stream().map(t -> new MealTargetCtx(t.name(),
            goal.kcal().multiply(shares.get(t)).divide(shareSum, 1, RoundingMode.DOWN),
            goal.protein().multiply(shares.get(t)).divide(shareSum, 1, RoundingMode.DOWN),
            goal.carbs().multiply(shares.get(t)).divide(shareSum, 1, RoundingMode.DOWN),
            goal.fat().multiply(shares.get(t)).divide(shareSum, 1, RoundingMode.DOWN))).toList();
        MealContext context = new MealContext(today, date, basics.profile(), InsightDataLoader.targets(target),
            mealTargets, avoid, candidates.stream().map(c -> new CandidateCtx(c.code(), c.food().name(),
                c.food().group().name(), c.food().serving(), c.food().kcal(), c.food().protein(), c.food().carbs(),
                c.food().fat())).toList());
        String task = "Mục tiêu cá nhân: " + goalName(objective)
            + ". Không tự tính lại chỉ tiêu cá nhân. Gợi ý thực đơn ngày " + date + " cho các bữa: "
            + mealTypes.stream().map(MealType::name).collect(Collectors.joining(", "))
            + ". Mỗi bữa trên xuất hiện đúng 1 lần trong \"meals\" (không thêm bữa khác), 1–" + MAX_ITEMS_PER_MEAL
            + " món khác nhau mỗi bữa, \"code\" phải lấy từ candidates, \"servings\" từ 0.5 đến 3 (bước 0.5). "
            + guidance(objective) + " Mục tiêu cho các bữa đã chọn: " + goal.kcal() + " kcal, "
            + goal.protein() + " g đạm, " + goal.carbs() + " g tinh bột, " + goal.fat() + " g béo."
            + (avoid == null ? "" : " Người dùng không ăn: " + InsightJson.truncate(avoid, 200) + ".");
        Set<MealType> wanted = EnumSet.copyOf(mealTypes);
        StructuredGenerator.Validator<Draft> validator = (content, errors) -> {
            Draft draft = validate(content, errors, wanted, byCode);
            if (draft == null) return null;
            List<Pick> fitted = fitServings(draft.picks(), goal, shares, objective);
            if (fitted.isEmpty()) {
                errors.add("Ngay cả 0,5 phần mỗi món vẫn vượt giới hạn. Hãy chọn ít món hơn hoặc đổi món.");
                return null;
            }
            String reason = "Mục tiêu " + goalName(objective) + ". " + guidance(objective);
            if (fitted.equals(draft.picks()) && draft.rationale() != null) reason += " " + draft.rationale();
            return new Draft(reason, fitted);
        };

        String requestJson = json.write(request);
        StructuredGenerator.Result<Draft> result;
        try {
            result = generator.generate(InsightPrompts.MEAL, context, task, InsightPrompts.MEAL_SCHEMA, validator,
                aiLeft);
        } catch (StructuredGenerator.Failed f) {
            if (f.getCalls() > 0) {
                store.insert(new AiInsightStore.NewRow(UUID.randomUUID(), userId, Domain.NUTRITION, today,
                    Kind.MEAL_SUGGESTION, requestJson, null, AiInsightStore.FAILED, f.getCode(), f.getCalls(), null,
                    null, null, null, now()));
            }
            throw InsightErrors.failure(f.getCode());
        }

        List<Pick> picks = result.value().picks();
        MealSuggestion suggestion = build(UUID.randomUUID(), date, result.value().rationale(), mealTypes, picks, goal,
            left == InsightService.UNLIMITED ? left : left - 1);
        try {
            store.insert(new AiInsightStore.NewRow(suggestion.id(), userId, Domain.NUTRITION, today,
                Kind.MEAL_SUGGESTION, requestJson, json.write(suggestion), AiInsightStore.SUCCEEDED, null,
                result.calls(), request.clientRequestId(), result.model(), result.promptTokens(),
                result.completionTokens(), now()));
        } catch (DuplicateKeyException e) {
            MealSuggestion stored = replay(userId, request.clientRequestId(), today);
            if (stored != null) {
                return withImages(stored);
            }
            throw e;
        }
        return withImages(suggestion);
    }

    /** Món không thích + dị ứng đã lưu trong hồ sơ + "không ăn" của lần gọi này, bỏ trùng (không phân biệt hoa thường). */
    private static String avoidList(Preferences preferences, String requested) {
        List<String> items = new ArrayList<>(preferences.dislikedFoods());
        items.addAll(preferences.allergies());
        if (requested != null) {
            items.addAll(List.of(requested.split(",")));
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String item : items) {
            if (!item.isBlank()) {
                unique.putIfAbsent(item.strip().toLowerCase(Locale.ROOT), item.strip());
            }
        }
        return unique.isEmpty() ? null : String.join(", ", unique.values());
    }

    /**
     * Thêm mọi món của gợi ý vào thực đơn ngày đó trong một giao dịch; chỉ một lần (409). Của người khác hoặc
     * không tồn tại → 404; món đã ẩn → 422 FOOD_INACTIVE (không thêm món nào).
     */
    public MealPlanResponse apply(UUID userId, UUID suggestionId) {
        return tx.execute(status -> {
            userRepository.findForUpdate(userId).orElseThrow(InsightErrors::userNotFound);
            consent.requirePersonalization(userId);
            Row row = store.findOwnedForUpdate(suggestionId, userId)
                .filter(r -> r.kind() == Kind.MEAL_SUGGESTION && r.succeeded() && r.resultJson() != null)
                .orElseThrow(InsightErrors::notFound);
            if (row.appliedAt() != null) {
                throw new ApiException(HttpStatus.CONFLICT, "SUGGESTION_ALREADY_APPLIED",
                    "Gợi ý này đã được áp dụng");
            }
            MealSuggestion s = json.read(row.resultJson(), MealSuggestion.class);
            Basics basics = loader.basics(userId);
            var before = mealPlanService.plannedNutrition(userId, s.date());
            MealNutrition goal = checkCurrentGoal(s, row, basics, before);
            List<AddEntryRequest> entries = new ArrayList<>();
            for (SuggestedMeal meal : s.meals()) {
                for (SuggestedFood item : meal.items()) {
                    entries.add(new AddEntryRequest(s.date(), meal.mealType(), item.foodId(),
                        item.servings().setScale(2, RoundingMode.HALF_UP)));
                }
            }
            MealPlanResponse plan = mealPlanService.applySuggestion(userId, s.date(), entries);
            MealNutrition after = mealPlanService.plannedNutrition(userId, s.date()).total();
            MealNutrition added = before.total().remainingOf(after);
            if (!allowed(added, goal, FitnessGoal.valueOf(basics.profile().goal()))) throw budgetError();
            store.markApplied(row.id(), now());
            return plan;
        });
    }

    // Resolve short-lived links on every response, including idempotent retries.
    private MealSuggestion withImages(MealSuggestion s) {
        var images = media.foodImages(s.meals().stream().flatMap(m -> m.items().stream())
            .map(SuggestedFood::foodId).distinct().toList());
        var meals = s.meals().stream().map(m -> new SuggestedMeal(m.mealType(), m.items().stream()
            .map(f -> new SuggestedFood(f.foodId(), f.foodName(), images.getOrDefault(f.foodId(), f.imageUrl()),
                f.servings(), f.kcal(), f.protein(), f.carbs(), f.fat())).toList())).toList();
        return new MealSuggestion(s.id(), s.date(), s.rationale(), meals, s.totals(), s.target(),
            s.applied(), s.suggestionsLeft());
    }

    private MealNutrition checkCurrentGoal(MealSuggestion suggestion, Row row, Basics basics, PlannedNutrition planned) {
        NutritionTarget target = basics.target();
        if (target == null) throw InsightErrors.profileRequired();
        MealSuggestionRequest request = json.read(row.requestJson(), MealSuggestionRequest.class);
        boolean four = Integer.valueOf(4).equals(request.mealsPerDay())
            || suggestion.meals().stream().anyMatch(m -> m.mealType() == MealType.SNACK);
        MealNutrition daily = new MealNutrition(target.getCaloriesKcal(), target.getProteinG(),
            target.getCarbsG(), target.getFatG());
        MealNutrition goal = budget(daily, suggestion.meals().stream().map(SuggestedMeal::mealType).toList(),
            four, planned);
        var limit = goal.rounded();
        Macros previous = suggestion.target();
        if (previous == null || previous.kcal().compareTo(limit.kcal()) != 0
                || previous.protein().compareTo(limit.proteinG()) != 0
                || previous.carbs().compareTo(limit.carbsG()) != 0 || previous.fat().compareTo(limit.fatG()) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "MEAL_TARGET_CHANGED",
                "Mục tiêu hoặc phần dinh dưỡng còn lại đã thay đổi. Hãy tạo lại thực đơn.");
        }
        return goal;
    }

    private MealSuggestion replay(UUID userId, UUID clientRequestId, LocalDate today) {
        Row row = store.byClientRequest(userId, clientRequestId).orElse(null);
        if (row == null) {
            return null;
        }
        if (row.kind() != Kind.MEAL_SUGGESTION || !row.succeeded()) {
            throw InsightErrors.requestIdReused();
        }
        MealSuggestion saved = json.read(row.resultJson(), MealSuggestion.class);
        if (row.appliedAt() == null) checkCurrentGoal(saved, row, loader.basics(userId),
            mealPlanService.plannedNutrition(userId, saved.date()));
        return saved.with(row.appliedAt() != null, insightService.suggestionsLeft(userId, Domain.NUTRITION, today));
    }

    static List<MealType> mealTypes(List<MealType> requested, int mealsPerDay) {
        if (requested != null && !requested.isEmpty()) {
            return List.copyOf(new LinkedHashSet<>(requested.stream().sorted().toList()));
        }
        return mealsPerDay == 4
            ? List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK)
            : List.of(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER);
    }

    /** Tỉ lệ kcal mỗi bữa: 3 bữa 25/37,5/37,5 %; 4 bữa 25/32,5/32,5/10 %. */
    static BigDecimal share(MealType type, boolean fourMeals) {
        return switch (type) {
            case BREAKFAST -> new BigDecimal("0.25");
            case LUNCH, DINNER -> fourMeals ? new BigDecimal("0.325") : new BigDecimal("0.375");
            case SNACK -> new BigDecimal("0.10");
        };
    }

    private static MealNutrition scale(MealNutrition n, BigDecimal factor) {
        return new MealNutrition(n.kcal().multiply(factor), n.protein().multiply(factor), n.carbs().multiply(factor),
            n.fat().multiply(factor));
    }

    private List<FoodRow> loadFoods() {
        return jdbc.query("""
            SELECT f.id, f.name, f.search_name, c.code, f.serving_description, f.calories_per_serving,
                   f.protein_g_per_serving, f.carbs_g_per_serving, f.fat_g_per_serving, f.image_url
            FROM foods f JOIN food_categories c ON c.id = f.category_id
            WHERE f.is_active = TRUE AND f.data_quality <> 'DEMO' AND f.calories_per_serving > 0
            ORDER BY f.name, f.id
            """, (rs, n) -> new FoodRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
            rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
            rs.getBigDecimal(9), rs.getString(10)));
    }

    /** Một từ khóa "không ăn": {@code accented} = so khớp trên tên có dấu (chữ thường), ngược lại không dấu. */
    record AvoidTerm(String text, boolean accented) {
    }

    /** Tách danh sách "không ăn" thành từ khóa (kèm từ đồng nghĩa phổ biến), giữ dấu nếu người dùng gõ có dấu. */
    static List<AvoidTerm> avoidTerms(String avoid) {
        if (avoid == null || avoid.isBlank()) {
            return List.of();
        }
        Set<AvoidTerm> terms = new LinkedHashSet<>();
        for (String part : AVOID_SPLIT.split(avoid.toLowerCase(Locale.ROOT))) {
            String plain = SearchText.normalize(part);
            if (plain.length() < 2) {
                continue;
            }
            String lower = accentedLower(part);
            boolean accented = !lower.equals(plain);
            terms.add(new AvoidTerm(accented ? lower : plain, accented));
            for (String syn : AVOID_SYNONYMS.getOrDefault(plain, List.of())) {
                terms.add(accented ? new AvoidTerm(syn, true) : new AvoidTerm(SearchText.normalize(syn), false));
            }
        }
        return List.copyOf(terms);
    }

    private static String accentedLower(String value) {
        String nfc = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        return nfc.replaceAll("\\s+", " ").strip();
    }

    /** Bỏ món có tên chứa trọn một từ khóa "không ăn"; "hải sản" bỏ cả danh mục ngao, ốc. */
    static List<FoodRow> avoidFilter(List<FoodRow> foods, String avoid) {
        List<AvoidTerm> terms = avoidTerms(avoid);
        if (terms.isEmpty()) {
            return foods;
        }
        boolean seafood = terms.stream().anyMatch(t -> SearchText.normalize(t.text()).equals("hai san"));
        List<FoodRow> out = new ArrayList<>();
        for (FoodRow f : foods) {
            String plain = " " + SearchText.normalize(f.nameSearch()) + " " + SearchText.normalize(f.name()) + " ";
            String accented = " " + accentedLower(f.name()).replaceAll("[^\\p{L}\\p{N}]+", " ") + " ";
            boolean hit = seafood && AVOID_CATEGORIES_SEAFOOD.contains(f.categoryCode());
            for (AvoidTerm t : terms) {
                if (hit) {
                    break;
                }
                hit = (t.accented() ? accented : plain).contains(" " + t.text() + " ");
            }
            if (!hit) {
                out.add(f);
            }
        }
        return out;
    }

    /**
     * Mỗi nhóm lấy ngẫu nhiên có trọng số theo kcal và tỷ lệ dưỡng chất còn lại (Efraimidis–Spirakis).
     * Bữa chính: ~45 món chính + 10 món phụ (tráng miệng); có SNACK: thêm 15 món phụ.
     */
    static List<Candidate> candidates(List<FoodRow> foods, List<MealType> mealTypes, Map<MealType, BigDecimal> shares,
                                      MealNutrition goal, Random random) {
        BigDecimal shareSum = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal dailyKcal = goal.kcal().divide(shareSum, 6, RoundingMode.HALF_UP);
        boolean main = mealTypes.stream().anyMatch(t -> t != MealType.SNACK);
        boolean snack = mealTypes.contains(MealType.SNACK);
        double mainMeal = mealTypes.stream().filter(t -> t != MealType.SNACK)
            .mapToDouble(t -> dailyKcal.multiply(shares.get(t)).doubleValue()).average().orElse(600);
        double mainDish = Math.max(150, mainMeal * 0.6);
        double snackDish = snack ? Math.max(80, dailyKcal.multiply(shares.get(MealType.SNACK)).doubleValue()) : 150;
        int mainCount = main ? MAIN_CANDIDATES : 0;
        int snackCount = (snack ? SNACK_CANDIDATES : 0) + (main ? 10 : 0) + (snack && !main ? 15 : 0);

        List<FoodRow> picked = new ArrayList<>();
        picked.addAll(sample(foods.stream().filter(f -> f.group() == Group.MAIN).toList(), goal, mainDish, mainCount,
            random));
        picked.addAll(sample(foods.stream().filter(f -> f.group() == Group.SNACK).toList(), goal, snackDish, snackCount,
            random));
        List<Candidate> out = new ArrayList<>();
        for (FoodRow f : picked) {
            out.add(new Candidate("F" + (out.size() + 1), f));
        }
        return out;
    }

    private static List<FoodRow> sample(List<FoodRow> pool, MealNutrition goal, double targetKcal,
                                        int count, Random random) {
        if (count <= 0 || pool.isEmpty()) {
            return List.of();
        }
        record Keyed(FoodRow food, double key) {
        }
        List<Keyed> keyed = new ArrayList<>(pool.size());
        for (FoodRow f : pool) {
            // Compare the dish with the user's remaining macro proportions at the same energy.
            MealNutrition proportional = scale(goal, f.kcal().divide(goal.kcal(), 10, RoundingMode.HALF_UP));
            double mismatch = distance(portion(f, BigDecimal.ONE), proportional);
            double energyGap = gap(f.kcal(), BigDecimal.valueOf(targetKcal));
            double weight = 1.0 / (1.0 + energyGap * 4 + mismatch);
            double u = Math.max(1e-12, random.nextDouble());
            keyed.add(new Keyed(f, Math.log(u) / weight));
        }
        keyed.sort(Comparator.comparingDouble(Keyed::key).reversed());
        return keyed.stream().limit(count).map(Keyed::food).toList();
    }

    static Draft validate(JsonNode content, List<String> errors, Set<MealType> wanted, Map<String, Candidate> byCode) {
        String rationale = InsightJson.text(content, "rationale");
        JsonNode meals = content.get("meals");
        if (meals == null || !meals.isArray()) {
            errors.add("Thiếu \"meals\" (mảng bữa)");
            return null;
        }
        Set<MealType> seenMeals = EnumSet.noneOf(MealType.class);
        List<Pick> picks = new ArrayList<>();
        for (JsonNode meal : meals) {
            String typeText = InsightJson.text(meal, "mealType");
            MealType type = null;
            try {
                type = typeText == null ? null : MealType.valueOf(typeText.toUpperCase());
            } catch (IllegalArgumentException e) {
                // báo lỗi bên dưới
            }
            if (type == null || !wanted.contains(type)) {
                errors.add("Bữa \"" + (typeText == null ? "" : InsightJson.truncate(typeText, 20))
                    + "\" không nằm trong các bữa được yêu cầu");
                continue;
            }
            if (!seenMeals.add(type)) {
                errors.add("Bữa " + type + " xuất hiện nhiều lần");
                continue;
            }
            JsonNode items = meal.get("items");
            if (items == null || !items.isArray() || items.isEmpty() || items.size() > MAX_ITEMS_PER_MEAL) {
                errors.add("Bữa " + type + ": cần 1–" + MAX_ITEMS_PER_MEAL + " món");
                continue;
            }
            Set<String> seen = new HashSet<>();
            for (JsonNode item : items) {
                String code = InsightJson.text(item, "code");
                Candidate c = code == null ? null : byCode.get(code.toUpperCase());
                if (c == null) {
                    errors.add("Bữa " + type + ": mã món \"" + (code == null ? "" : InsightJson.truncate(code, 20))
                        + "\" không có trong candidates");
                    continue;
                }
                if (!seen.add(c.code())) {
                    errors.add("Bữa " + type + ": món " + c.code() + " bị lặp");
                    continue;
                }
                BigDecimal servings = InsightJson.decimal(item, "servings");
                if (servings == null || servings.compareTo(MIN_SERVINGS) < 0 || servings.compareTo(MAX_SERVINGS) > 0) {
                    errors.add("Bữa " + type + ", " + c.code() + ": servings phải từ 0.5 đến 3");
                    continue;
                }
                picks.add(new Pick(type, c, roundServings(servings)));
            }
        }
        for (MealType t : wanted) {
            if (!seenMeals.contains(t)) {
                errors.add("Thiếu bữa " + t);
            }
        }
        return errors.isEmpty() ? new Draft(rationale == null ? null : InsightJson.truncate(rationale, 600), picks)
            : null;
    }

    /** Làm tròn bội 0,5 trong [0,5; 3]. */
    static BigDecimal roundServings(BigDecimal value) {
        BigDecimal rounded = value.divide(STEP, 0, RoundingMode.HALF_UP).multiply(STEP);
        if (rounded.compareTo(MIN_SERVINGS) < 0) {
            rounded = MIN_SERVINGS;
        }
        if (rounded.compareTo(MAX_SERVINGS) > 0) {
            rounded = MAX_SERVINGS;
        }
        return rounded.setScale(1, RoundingMode.UNNECESSARY);
    }

    private static String goalName(FitnessGoal goal) {
        return switch (goal) {
            case GAIN_MUSCLE -> "tăng cơ";
            case GAIN_WEIGHT -> "tăng cân";
            case LOSE_WEIGHT -> "giảm cân";
            case MAINTAIN_WEIGHT -> "duy trì cân nặng";
        };
    }

    private static String guidance(FitnessGoal objective) {
        return switch (objective) {
            case GAIN_WEIGHT -> "Chọn khẩu phần sát mục tiêu kcal nhất, có thể cao hơn. Nếu hai khẩu phần lệch bằng nhau, ưu tiên khẩu phần đủ kcal.";
            case GAIN_MUSCLE -> "Ưu tiên đủ đạm và kcal, đồng thời cân đối tinh bột và chất béo.";
            case LOSE_WEIGHT, MAINTAIN_WEIGHT -> "Chọn khẩu phần sát mục tiêu nhưng không vượt kcal, cân đối đạm, tinh bột và chất béo.";
        };
    }

    static boolean allowed(MealNutrition actual, MealNutrition goal, FitnessGoal objective) {
        return switch (objective) {
            case LOSE_WEIGHT, MAINTAIN_WEIGHT -> actual.kcal().compareTo(goal.kcal()) <= 0;
            case GAIN_WEIGHT, GAIN_MUSCLE -> true;
        };
    }

    private static ApiException budgetError() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "MEAL_BUDGET_EXCEEDED",
            "Gợi ý vượt phần dinh dưỡng còn lại. Hãy kiểm tra thực đơn trong ngày hoặc chọn ít bữa hơn.");
    }

    static MealNutrition budget(MealNutrition daily, List<MealType> requested, boolean four, PlannedNutrition planned) {
        BigDecimal share = requested.stream().map(m -> share(m, four)).reduce(BigDecimal.ZERO, BigDecimal::add);
        // When all remaining meals are requested, cover what earlier meals actually left.
        boolean complete = mealTypes(null, four ? 4 : 3).stream()
            .allMatch(m -> requested.contains(m) || planned.meals().contains(m));
        MealNutrition cap = complete ? daily : scale(daily, share);
        MealNutrition left = planned.total().remainingOf(daily);
        return new MealNutrition(cap.kcal().min(left.kcal()).max(BigDecimal.ZERO),
            cap.protein().min(left.protein()).max(BigDecimal.ZERO),
            cap.carbs().min(left.carbs()).max(BigDecimal.ZERO),
            cap.fat().min(left.fat()).max(BigDecimal.ZERO));
    }

    private static MealNutrition portion(FoodRow f, BigDecimal servings) {
        return MealNutrition.of(servings, f.kcal(), f.protein(), f.carbs(), f.fat());
    }

    // Compare proportions of personal targets, not raw grams against kcal.
    private static double gap(BigDecimal actual, BigDecimal target) {
        if (target.signum() == 0) return actual.signum() == 0 ? 0 : 1;
        double difference = 1 - actual.doubleValue() / target.doubleValue();
        return difference * difference;
    }

    static double distance(MealNutrition actual, MealNutrition target) {
        return gap(actual.kcal(), target.kcal()) + gap(actual.protein(), target.protein())
            + gap(actual.carbs(), target.carbs()) + gap(actual.fat(), target.fat());
    }

    private static double muscleGap(BigDecimal actual, BigDecimal target) {
        double error = gap(actual, target);
        return actual.compareTo(target) < 0 ? 2 * error : error;
    }

    // Compare partial plans against their cumulative share, then the full personal target.
    private static Comparator<Option> preference(FitnessGoal objective, MealNutrition target) {
        Comparator<Option> balanced = Comparator.comparingDouble(o -> distance(o.total(), target));
        return switch (objective) {
            case GAIN_WEIGHT -> Comparator.<Option, BigDecimal>comparing(o ->
                    o.total().kcal().subtract(target.kcal()).abs())
                .thenComparing(o -> o.total().kcal().compareTo(target.kcal()) < 0)
                .thenComparing(balanced);
            case GAIN_MUSCLE -> Comparator.<Option>comparingDouble(o ->
                    muscleGap(o.total().protein(), target.protein()) + muscleGap(o.total().kcal(), target.kcal()))
                .thenComparing(balanced);
            // Give energy the same weight as the three macro deviations combined.
            case LOSE_WEIGHT, MAINTAIN_WEIGHT -> Comparator.comparingDouble(o ->
                distance(o.total(), target) + 2 * gap(o.total().kcal(), target.kcal()));
        };
    }

    private record Option(List<Pick> items, MealNutrition total) {
        static final Option EMPTY = new Option(List.of(), MealNutrition.ZERO);

        Option combine(Option other) {
            List<Pick> merged = new ArrayList<>(items);
            merged.addAll(other.items);
            return new Option(merged, total.plus(other.total));
        }
    }

    // At most four foods per meal, each omitted or served in 0.5 steps up to 3.
    private static List<Option> portions(List<Pick> picks, MealNutrition goal, FitnessGoal objective) {
        List<Option> options = new ArrayList<>();
        options.add(Option.EMPTY);
        for (Pick pick : picks) {
            int before = options.size();
            for (BigDecimal n = MIN_SERVINGS; n.compareTo(MAX_SERVINGS) <= 0; n = n.add(STEP)) {
                Option item = new Option(List.of(pick.withServings(n)), portion(pick.candidate().food(), n));
                for (int i = 0; i < before; i++) {
                    Option option = options.get(i).combine(item);
                    if (allowed(option.total(), goal, objective)) options.add(option);
                }
            }
        }
        options.remove(0);
        return options;
    }

    private static final int SEARCH_WIDTH = 64;

    // Keep alternatives across meals so a surplus in one meal can offset a shortfall in another.
    static List<Pick> fitServings(List<Pick> picks, MealNutrition goal, Map<MealType, BigDecimal> shares,
                                  FitnessGoal objective) {
        BigDecimal sum = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal covered = BigDecimal.ZERO;
        List<Option> plans = List.of(Option.EMPTY);
        for (var meal : shares.entrySet()) {
            List<Pick> selected = picks.stream().filter(p -> p.mealType() == meal.getKey()).toList();
            List<Option> choices = portions(selected, goal, objective);
            MealNutrition mealGoal = scale(goal, meal.getValue().divide(sum, 10, RoundingMode.HALF_UP));
            choices.sort(preference(objective, mealGoal));
            // Retain minimum portions even if the best matches leave no room for later meals.
            List<Option> shortlist = new ArrayList<>(choices.stream().limit(SEARCH_WIDTH).toList());
            choices.stream().skip(SEARCH_WIDTH).filter(o -> o.items().size() == 1
                && o.items().get(0).servings().compareTo(MIN_SERVINGS) == 0).forEach(shortlist::add);
            covered = covered.add(meal.getValue());
            MealNutrition partialGoal = scale(goal, covered.divide(sum, 10, RoundingMode.HALF_UP));
            List<Option> next = new ArrayList<>();
            for (Option plan : plans) {
                for (Option choice : shortlist) {
                    Option combined = plan.combine(choice);
                    if (allowed(combined.total(), goal, objective)) next.add(combined);
                }
            }
            if (next.isEmpty()) return List.of();
            next.sort(preference(objective, partialGoal));
            plans = next.stream().limit(SEARCH_WIDTH).toList();
        }
        return plans.get(0).items();
    }

    /** Tổng kcal/macro do backend tính từ dữ liệu món (không lấy số của AI). */
    static MealSuggestion build(UUID id, LocalDate date, String rationale, List<MealType> mealTypes, List<Pick> picks,
                                MealNutrition goal, int suggestionsLeft) {
        Map<MealType, List<SuggestedFood>> byMeal = new HashMap<>();
        MealNutrition total = MealNutrition.ZERO;
        for (Pick p : picks) {
            FoodRow f = p.candidate().food();
            MealNutrition n = MealNutrition.of(p.servings(), f.kcal(), f.protein(), f.carbs(), f.fat());
            var r = n.rounded();
            byMeal.computeIfAbsent(p.mealType(), t -> new ArrayList<>()).add(new SuggestedFood(f.id(), f.name(),
                f.imageUrl(), p.servings(), r.kcal(), r.proteinG(), r.carbsG(), r.fatG()));
            total = total.plus(n);
        }
        List<SuggestedMeal> meals = mealTypes.stream()
            .map(t -> new SuggestedMeal(t, byMeal.getOrDefault(t, List.of()))).toList();
        var t = total.rounded();
        Macros totals = new Macros(t.kcal(), t.proteinG(), t.carbsG(), t.fatG());
        var limit = goal.rounded();
        Macros target = new Macros(limit.kcal(), limit.proteinG(), limit.carbsG(), limit.fatG());
        return new MealSuggestion(id, date, rationale, meals, totals, target, false, suggestionsLeft);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
