package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.AiProperties;
import com.viegym.backend.ai.insight.AiInsightStore.Row;
import com.viegym.backend.ai.insight.InsightDataLoader.HealthSnapshot;
import com.viegym.backend.ai.insight.InsightDataLoader.NutritionSnapshot;
import com.viegym.backend.ai.insight.InsightDataLoader.TrainingSnapshot;
import com.viegym.backend.ai.insight.InsightDtos.Domain;
import com.viegym.backend.ai.insight.InsightDtos.Evaluation;
import com.viegym.backend.ai.insight.InsightDtos.InsightView;
import com.viegym.backend.ai.insight.InsightDtos.Kind;
import com.viegym.backend.ai.insight.InsightDtos.Reminder;
import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.meal.entity.MealType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Nhắc nhở cho tab Tập luyện / Thực đơn (docs/45) và đánh giá sức khỏe tổng hợp bằng AI (docs/48). Đánh giá tự động 1 lần/ngày
 * (cache trong ai_insights) và làm mới tối đa 2 lần/ngày/domain. Gọi AI ngoài giao dịch DB (BR-AI05).
 */
@Service
public class InsightService {
    static final int REFRESHES_PER_DAY = 2;
    static final int SUGGESTIONS_PER_DAY = 3;
    /** refreshesLeft/suggestionsLeft khi tắt hạn mức. */
    static final int UNLIMITED = -1;
    static final int MAX_SUMMARY = 600;
    static final int MAX_POINTS = 3;
    static final int MAX_POINT = 200;
    private static final String TRIGGER_AUTO = "AUTO";
    private static final String TRIGGER_REFRESH = "REFRESH";

    private final AiProperties properties;
    private final InsightDataLoader loader;
    private final AiInsightStore store;
    private final AiQuota quota;
    private final StructuredGenerator generator;
    private final InsightJson json;
    private final UserRepository userRepository;
    private final Clock clock;

    public InsightService(AiProperties properties, InsightDataLoader loader, AiInsightStore store, AiQuota quota,
                          StructuredGenerator generator, InsightJson json, UserRepository userRepository,
                          Clock clock) {
        this.properties = properties;
        this.loader = loader;
        this.store = store;
        this.quota = quota;
        this.generator = generator;
        this.json = json;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** Dữ liệu chung của một lần xem: đủ điều kiện đánh giá chưa, context gửi AI, phần nhắc nhở. */
    private record Prepared(Domain domain, User user, LocalDate today, boolean hasActivePlan, boolean eligible,
                            boolean canSuggest, List<Reminder> reminders, Object context, String task) {
    }

    /** Chỉ nhắc nhở + trạng thái gợi ý; không gọi AI, không đánh giá (docs/48). */
    public InsightView training(UUID userId) {
        return withoutEvaluation(prepareTraining(userId));
    }

    public InsightView nutrition(UUID userId, LocalDate date) {
        return withoutEvaluation(prepareNutrition(userId, date));
    }

    public InsightView health(UUID userId) {
        return run(prepareHealth(userId), false);
    }

    public InsightView refreshHealth(UUID userId) {
        return run(prepareHealth(userId), true);
    }

    private InsightView withoutEvaluation(Prepared p) {
        return view(p, null, null, 0, suggestionsLeft(p.user().getId(), p.domain(), p.today()));
    }

    private Prepared prepareHealth(UUID userId) {
        HealthSnapshot s = loader.health(userId);
        User user = userRepository.findById(userId).orElseThrow(InsightErrors::userNotFound);
        String task = "Đánh giá tổng hợp sức khỏe (ngày " + s.today() + "): tập luyện 28 ngày qua, ăn uống 7 ngày "
            + "qua (so với mục tiêu dinh dưỡng, tỉ lệ món đã ăn) và cân nặng so với mục tiêu trong hồ sơ. Nêu điểm "
            + "tốt, điểm cần cải thiện và tối đa 3 việc nên làm trong tuần tới.";
        return new Prepared(Domain.HEALTH, user, s.today(), s.hasData(), s.hasData(), false, List.of(), s.context(),
            task);
    }

    private Prepared prepareTraining(UUID userId) {
        TrainingSnapshot s = loader.training(userId);
        User user = userRepository.findById(userId).orElseThrow(InsightErrors::userNotFound);
        return new Prepared(Domain.TRAINING, user, s.today(), s.hasActivePlan(), false,
            !s.hasActivePlan(), InsightReminders.training(s), s.context(), null);
    }

    private Prepared prepareNutrition(UUID userId, LocalDate date) {
        NutritionSnapshot s = loader.nutrition(userId, date);
        User user = userRepository.findById(userId).orElseThrow(InsightErrors::userNotFound);
        boolean hasEntries = s.plan().entryCount() > 0;
        boolean canSuggest = s.plan().meals().get(MealType.BREAKFAST).isEmpty()
            || s.plan().meals().get(MealType.LUNCH).isEmpty() || s.plan().meals().get(MealType.DINNER).isEmpty();
        return new Prepared(Domain.NUTRITION, user, s.today(), hasEntries, false, canSuggest,
            InsightReminders.nutrition(s), s.context(), null);
    }

    private InsightView run(Prepared p, boolean refresh) {
        List<Row> rows = store.forDay(p.user().getId(), p.domain(), p.today(), Kind.EVALUATION);
        Row latest = null;
        int refreshesUsed = 0;
        boolean invalidToday = false;
        for (Row r : rows) {
            if (r.succeeded()) {
                latest = r;
                if (TRIGGER_REFRESH.equals(trigger(r))) {
                    refreshesUsed++;
                }
            } else if (InsightErrors.AI_INVALID_OUTPUT.equals(r.errorCode())) {
                invalidToday = true;
            }
        }
        int suggestionsLeft = 0;
        // -1 = không giới hạn (viegym.ai.limits-enabled=false).
        int refreshesLeft = properties.limitsEnabled() ? Math.max(0, REFRESHES_PER_DAY - refreshesUsed) : UNLIMITED;

        if (!p.eligible()) {
            return view(p, null, null, refreshesLeft, suggestionsLeft);
        }
        if (!refresh) {
            if (latest != null) {
                return view(p, json.read(latest.resultJson(), Evaluation.class), null, refreshesLeft, suggestionsLeft);
            }
            // AI đã trả sai 2 lần hôm nay: không tự gọi lại ở mỗi lần mở tab (người dùng vẫn bấm làm mới được).
            if (invalidToday) {
                return view(p, null, InsightErrors.AI_INVALID_OUTPUT, refreshesLeft, suggestionsLeft);
            }
            if (!properties.enabled()) {
                return view(p, null, InsightErrors.AI_DISABLED, refreshesLeft, suggestionsLeft);
            }
            try {
                Evaluation evaluation = evaluate(p, TRIGGER_AUTO);
                return view(p, evaluation, null, refreshesLeft, suggestionsLeft);
            } catch (ApiException e) {
                return view(p, null, e.getCode(), refreshesLeft, suggestionsLeft);
            }
        }
        if (properties.limitsEnabled() && refreshesUsed >= REFRESHES_PER_DAY) {
            throw InsightErrors.refreshLimit();
        }
        if (!properties.enabled()) {
            throw InsightErrors.disabled();
        }
        Evaluation evaluation = evaluate(p, TRIGGER_REFRESH);
        return view(p, evaluation, null, refreshesLeft == UNLIMITED ? UNLIMITED : refreshesLeft - 1,
            suggestionsLeft);
    }

    /** Ném ApiException với mã AI_RATE_LIMITED / AI_UNAVAILABLE / AI_INVALID_OUTPUT. */
    private Evaluation evaluate(Prepared p, String trigger) {
        User user = p.user();
        int left = quota.require(user, now());
        String system = InsightPrompts.EVALUATION_HEALTH;
        String request = json.write(Map.of("trigger", trigger, "date", p.today().toString()));
        StructuredGenerator.Result<Evaluation> result;
        try {
            result = generator.generate(system, p.context(), p.task(), InsightPrompts.EVALUATION_SCHEMA,
                InsightService::validate, left);
        } catch (StructuredGenerator.Failed f) {
            if (f.getCalls() > 0) {
                store.insert(new AiInsightStore.NewRow(UUID.randomUUID(), user.getId(), p.domain(), p.today(),
                    Kind.EVALUATION, request, null, AiInsightStore.FAILED, f.getCode(), f.getCalls(), null, null,
                    null, null, now()));
            }
            throw InsightErrors.failure(f.getCode());
        }
        Instant now = now();
        Evaluation evaluation = new Evaluation(result.value().summary(), result.value().points(), now);
        store.insert(new AiInsightStore.NewRow(UUID.randomUUID(), user.getId(), p.domain(), p.today(),
            Kind.EVALUATION, request, json.write(evaluation), AiInsightStore.SUCCEEDED, null, result.calls(), null,
            result.model(), result.promptTokens(), result.completionTokens(), now));
        return evaluation;
    }

    static Evaluation validate(JsonNode content, List<String> errors) {
        String summary = InsightJson.text(content, "summary");
        if (summary == null) {
            errors.add("Thiếu \"summary\" (chuỗi không rỗng)");
        }
        List<String> points = new ArrayList<>();
        JsonNode array = content.get("points");
        if (array != null && array.isArray()) {
            for (JsonNode n : array) {
                if (n.isString() && !n.asString().isBlank() && points.size() < MAX_POINTS) {
                    points.add(InsightJson.truncate(n.asString().strip(), MAX_POINT));
                }
            }
        } else {
            errors.add("Thiếu \"points\" (mảng chuỗi)");
        }
        return errors.isEmpty() ? new Evaluation(InsightJson.truncate(summary, MAX_SUMMARY), points, null) : null;
    }

    /** -1 = không giới hạn. */
    int suggestionsLeft(UUID userId, Domain domain, LocalDate today) {
        if (!properties.limitsEnabled()) {
            return UNLIMITED;
        }
        Kind kind = domain == Domain.TRAINING ? Kind.PROGRAM_SUGGESTION : Kind.MEAL_SUGGESTION;
        long used = store.forDay(userId, domain, today, kind).stream().filter(Row::succeeded).count();
        return (int) Math.max(0, SUGGESTIONS_PER_DAY - used);
    }

    private String trigger(Row r) {
        if (r.requestJson() == null) {
            return null;
        }
        JsonNode node = json.read(r.requestJson(), JsonNode.class);
        return InsightJson.text(node, "trigger");
    }

    private static InsightView view(Prepared p, Evaluation evaluation, String error, int refreshesLeft,
                                    int suggestionsLeft) {
        return new InsightView(p.domain(), p.hasActivePlan(), p.reminders(), evaluation, error, refreshesLeft,
            suggestionsLeft, p.canSuggest());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
