package com.viegym.backend.ai.insight;

import com.viegym.backend.ai.AiProperties;
import com.viegym.backend.ai.insight.AiInsightStore.Row;
import com.viegym.backend.ai.insight.InsightDataLoader.Basics;
import com.viegym.backend.ai.insight.InsightDtos.Domain;
import com.viegym.backend.ai.insight.InsightDtos.EquipmentChoice;
import com.viegym.backend.ai.insight.InsightDtos.Kind;
import com.viegym.backend.ai.insight.InsightDtos.ProgramSuggestion;
import com.viegym.backend.ai.insight.InsightDtos.ProgramSuggestionRequest;
import com.viegym.backend.ai.insight.InsightDtos.SuggestedDay;
import com.viegym.backend.ai.insight.InsightDtos.SuggestedExercise;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.exercise.MediaUrlResolver;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.MuscleGroup;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * AI gợi ý giáo án (docs/45 §4, §5): lọc ứng viên trước, AI chỉ chọn mã ngắn E1.., backend kiểm chặt kết quả.
 * Bản nháp đúng shape ProgramRequest; lưu vẫn qua POST /workout-programs (không có apply riêng).
 */
@Service
public class ProgramSuggestionService {
    static final Set<Integer> SESSION_MINUTES = Set.of(30, 45, 60, 90);
    static final int PER_MUSCLE_GROUP = 8;
    /** Từ số buổi này trong 28 ngày trở lên mới cho bài ADVANCED (§5: chưa tập/ít → BEGINNER+INTERMEDIATE). */
    static final int ADVANCED_SESSIONS_28D = 12;
    static final int MIN_SETS = 1;
    static final int MAX_SETS = 10;
    static final int MIN_REPS = 1;
    static final int MAX_REPS = 50;
    static final int MIN_REST = 30;
    static final int MAX_REST = 300;

    private final AiProperties properties;
    private final InsightDataLoader loader;
    private final AiInsightStore store;
    private final AiQuota quota;
    private final StructuredGenerator generator;
    private final InsightJson json;
    private final InsightService insightService;
    private final MediaUrlResolver mediaUrls;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final com.viegym.backend.media.CatalogMedia media;

    public ProgramSuggestionService(AiProperties properties, InsightDataLoader loader, AiInsightStore store,
                                    AiQuota quota, StructuredGenerator generator, InsightJson json,
                                    InsightService insightService, MediaUrlResolver mediaUrls, JdbcTemplate jdbc,
                                    Clock clock, com.viegym.backend.media.CatalogMedia media) {
        this.media = media;
        this.properties = properties;
        this.loader = loader;
        this.store = store;
        this.quota = quota;
        this.generator = generator;
        this.json = json;
        this.insightService = insightService;
        this.mediaUrls = mediaUrls;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Một bài ứng viên; {@code code} là mã ngắn gửi AI. */
    public record Candidate(String code, UUID id, String name, MuscleGroup muscleGroup, Equipment equipment,
                     Difficulty difficulty, String thumbnailUrl) {
    }

    /** Phần gửi AI của một ứng viên (không id nội bộ). */
    public record CandidateCtx(String code, String name, String muscleGroup, String equipment, String difficulty) {
    }

    public record RequestCtx(int daysPerWeek, String equipment, int sessionMinutes, int minExercisesPerDay,
                      int maxExercisesPerDay) {
    }

    public record ProgramContext(LocalDate today, InsightDataLoader.ProfileCtx profile, RequestCtx request,
                          int sessionsLast28Days, List<CandidateCtx> candidates) {
    }

    public record Draft(String name, String description, String rationale, List<SuggestedDay> days) {
    }

    public ProgramSuggestion suggest(UUID userId, ProgramSuggestionRequest request) {
        if (!SESSION_MINUTES.contains(request.sessionMinutes())) {
            throw ApiException.validation("sessionMinutes", "Thời lượng chỉ nhận 30, 45, 60 hoặc 90 phút");
        }
        Basics basics = loader.basics(userId);
        LocalDate today = basics.today();
        ProgramSuggestion replay = replay(userId, request.clientRequestId(), today);
        if (replay != null) {
            return replay;
        }
        if (!properties.enabled()) {
            throw InsightErrors.disabled();
        }
        int left = insightService.suggestionsLeft(userId, Domain.TRAINING, today);
        if (left == 0) {
            throw InsightErrors.suggestionLimit();
        }
        int aiLeft = quota.require(basics.user(), now());

        int sessions28 = loader.sessionsSince(userId, today.minusDays(InsightDataLoader.TRAINING_WINDOW_DAYS - 1));
        List<Candidate> candidates = candidates(request.equipment(), sessions28 >= ADVANCED_SESSIONS_28D,
            loader.exercisesDone(userId), ThreadLocalRandom.current());
        int[] range = exerciseRange(request.sessionMinutes());
        ProgramContext context = new ProgramContext(today, basics.profile(),
            new RequestCtx(request.daysPerWeek(), request.equipment().name(), request.sessionMinutes(), range[0],
                range[1]),
            sessions28, candidates.stream().map(c -> new CandidateCtx(c.code(), c.name(), c.muscleGroup().name(),
                c.equipment().name(), c.difficulty().name())).toList());
        String task = "Tạo giáo án " + request.daysPerWeek() + " buổi/tuần, mỗi buổi khoảng "
            + request.sessionMinutes() + " phút, dụng cụ: " + equipmentLabel(request.equipment()) + ". Ràng buộc: "
            + "đúng " + request.daysPerWeek() + " phần tử trong \"days\"; mỗi buổi " + range[0] + "–" + range[1]
            + " bài khác nhau; \"code\" phải lấy từ danh sách candidates; sets " + MIN_SETS + "–" + MAX_SETS
            + ", reps " + MIN_REPS + "–" + MAX_REPS + ", restSeconds " + MIN_REST + "–" + MAX_REST
            + ". Tên giáo án tối đa 100 ký tự, mô tả tối đa 300 ký tự, viết tiếng Việt.";
        Map<String, Candidate> byCode = candidates.stream()
            .collect(Collectors.toMap(Candidate::code, c -> c, (a, b) -> a, LinkedHashMap::new));
        StructuredGenerator.Validator<Draft> validator = (content, errors) ->
            validate(content, errors, request.daysPerWeek(), range[0], range[1], byCode, mediaUrls);

        String requestJson = json.write(request);
        StructuredGenerator.Result<Draft> result;
        try {
            result = generator.generate(InsightPrompts.PROGRAM, context, task, InsightPrompts.PROGRAM_SCHEMA,
                validator, aiLeft);
        } catch (StructuredGenerator.Failed f) {
            if (f.getCalls() > 0) {
                store.insert(new AiInsightStore.NewRow(UUID.randomUUID(), userId, Domain.TRAINING, today,
                    Kind.PROGRAM_SUGGESTION, requestJson, null, AiInsightStore.FAILED, f.getCode(), f.getCalls(),
                    null, null, null, null, now()));
            }
            throw InsightErrors.failure(f.getCode());
        }
        Draft d = result.value();
        ProgramSuggestion suggestion = withImages(new ProgramSuggestion(UUID.randomUUID(), d.name(),
            d.description(), d.rationale(), d.days(), left == InsightService.UNLIMITED ? left : left - 1));
        try {
            store.insert(new AiInsightStore.NewRow(suggestion.id(), userId, Domain.TRAINING, today,
                Kind.PROGRAM_SUGGESTION, requestJson, json.write(suggestion), AiInsightStore.SUCCEEDED, null,
                result.calls(), request.clientRequestId(), result.model(), result.promptTokens(),
                result.completionTokens(), now()));
        } catch (DuplicateKeyException e) {
            // Hai request cùng clientRequestId chạy song song: trả kết quả đã lưu trước.
            ProgramSuggestion stored = replay(userId, request.clientRequestId(), today);
            if (stored != null) {
                return stored;
            }
            throw e;
        }
        return suggestion;
    }

    private ProgramSuggestion replay(UUID userId, UUID clientRequestId, LocalDate today) {
        Row row = store.byClientRequest(userId, clientRequestId).orElse(null);
        if (row == null) {
            return null;
        }
        if (row.kind() != Kind.PROGRAM_SUGGESTION || !row.succeeded()) {
            throw InsightErrors.requestIdReused();
        }
        return withImages(json.read(row.resultJson(), ProgramSuggestion.class)
            .withSuggestionsLeft(insightService.suggestionsLeft(userId, Domain.TRAINING, today)));
    }

    /** Ảnh bài lấy từ media READY (URL ký có hạn nên tính lại mỗi lần trả); không có thì giữ ảnh cũ. */
    private ProgramSuggestion withImages(ProgramSuggestion s) {
        Map<UUID, String> ids = new HashMap<>();
        s.days().forEach(d -> d.exercises().forEach(e -> ids.put(e.exerciseId(), null)));
        Map<UUID, String> images = media.exerciseImages(ids);
        List<SuggestedDay> days = s.days().stream().map(d -> new SuggestedDay(d.name(), d.exercises().stream()
            .map(e -> new SuggestedExercise(e.exerciseId(), e.exerciseName(),
                images.getOrDefault(e.exerciseId(), e.thumbnailUrl()), e.muscleGroup(), e.targetSets(),
                e.targetReps(), e.restSeconds())).toList())).toList();
        return new ProgramSuggestion(s.id(), s.name(), s.description(), s.rationale(), days, s.suggestionsLeft());
    }

    static int[] exerciseRange(int minutes) {
        return switch (minutes) {
            case 30 -> new int[] {3, 4};
            case 45 -> new int[] {4, 5};
            case 60 -> new int[] {5, 6};
            default -> new int[] {6, 8};
        };
    }

    static Set<Equipment> allowedEquipment(EquipmentChoice choice) {
        return switch (choice) {
            case GYM -> Set.of(Equipment.values());
            case DUMBBELL_HOME -> Set.of(Equipment.NONE, Equipment.DUMBBELL, Equipment.BAND);
            case BODYWEIGHT -> Set.of(Equipment.NONE);
        };
    }

    private static String equipmentLabel(EquipmentChoice choice) {
        return switch (choice) {
            case GYM -> "phòng gym đầy đủ";
            case DUMBBELL_HOME -> "tại nhà với tạ đơn và dây kháng lực";
            case BODYWEIGHT -> "không dụng cụ (trọng lượng cơ thể)";
        };
    }

    /**
     * §5: lọc theo dụng cụ và độ khó, mỗi nhóm cơ ≤ 8 bài, ưu tiên bài đã từng tập rồi bài có ảnh; còn lại
     * xáo ngẫu nhiên để mỗi lần gợi ý khác nhau. Mã E1.. theo thứ tự nhóm cơ.
     */
    List<Candidate> candidates(EquipmentChoice choice, boolean allowAdvanced, Set<UUID> done, Random random) {
        Set<Equipment> equipment = allowedEquipment(choice);
        Set<Difficulty> difficulties = allowAdvanced ? Set.of(Difficulty.values())
            : Set.of(Difficulty.BEGINNER, Difficulty.INTERMEDIATE);
        record ExRow(UUID id, String name, MuscleGroup group, Equipment equipment, Difficulty difficulty,
                     String thumbnail, boolean hasImage) {
        }
        List<ExRow> rows = jdbc.query("""
            SELECT x.id, x.name, x.muscle_group, x.equipment, x.difficulty, x.thumbnail_url,
                   (COALESCE(TRIM(x.thumbnail_url), '') <> '' OR EXISTS (SELECT 1 FROM media_objects m
                       WHERE m.owner_type = 'EXERCISE' AND m.owner_id = x.id AND m.status = 'READY'
                         AND m.visibility = 'PUBLIC' AND m.media_type = 'IMAGE')) AS has_image
            FROM exercises x
            WHERE is_active = TRUE AND muscle_group IS NOT NULL AND equipment IS NOT NULL ORDER BY name, id
            """, (rs, n) -> new ExRow(rs.getObject(1, UUID.class), rs.getString(2),
            MuscleGroup.valueOf(rs.getString(3)), Equipment.valueOf(rs.getString(4)),
            Difficulty.valueOf(rs.getString(5)), rs.getString(6), rs.getBoolean(7)));
        Map<MuscleGroup, List<ExRow>> byGroup = new EnumMap<>(MuscleGroup.class);
        for (ExRow r : rows) {
            if (equipment.contains(r.equipment()) && difficulties.contains(r.difficulty())) {
                byGroup.computeIfAbsent(r.group(), g -> new ArrayList<>()).add(r);
            }
        }
        List<Candidate> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Map.Entry<MuscleGroup, List<ExRow>> e : byGroup.entrySet()) {
            List<ExRow> list = new ArrayList<>(e.getValue());
            Collections.shuffle(list, random);
            list.sort(Comparator.comparing((ExRow r) -> !done.contains(r.id()))
                .thenComparing(r -> !r.hasImage()));
            int taken = 0;
            for (ExRow r : list) {
                if (taken >= PER_MUSCLE_GROUP) {
                    break;
                }
                if (!names.add(r.name().toLowerCase())) {
                    continue;
                }
                out.add(new Candidate("E" + (out.size() + 1), r.id(), r.name(), r.group(), r.equipment(),
                    r.difficulty(), r.thumbnail()));
                taken++;
            }
        }
        return out;
    }

    static Draft validate(JsonNode content, List<String> errors, int daysPerWeek, int minExercises,
                          int maxExercises, Map<String, Candidate> byCode, MediaUrlResolver mediaUrls) {
        String name = InsightJson.text(content, "name");
        String description = InsightJson.text(content, "description");
        String rationale = InsightJson.text(content, "rationale");
        JsonNode days = content.get("days");
        if (days == null || !days.isArray()) {
            errors.add("Thiếu \"days\" (mảng buổi tập)");
            return null;
        }
        if (days.size() != daysPerWeek) {
            errors.add("Cần đúng " + daysPerWeek + " buổi trong \"days\", nhận được " + days.size());
        }
        List<SuggestedDay> out = new ArrayList<>();
        int dayNo = 0;
        for (JsonNode day : days) {
            dayNo++;
            String label = "Buổi " + dayNo;
            String dayName = InsightJson.text(day, "name");
            if (dayName == null) {
                dayName = label;
            }
            JsonNode exercises = day.get("exercises");
            if (exercises == null || !exercises.isArray()) {
                errors.add(label + ": thiếu \"exercises\"");
                continue;
            }
            if (exercises.size() < minExercises || exercises.size() > maxExercises) {
                errors.add(label + ": cần " + minExercises + "–" + maxExercises + " bài, nhận được "
                    + exercises.size());
            }
            List<SuggestedExercise> items = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (JsonNode ex : exercises) {
                String code = InsightJson.text(ex, "code");
                Candidate c = code == null ? null : byCode.get(code.toUpperCase());
                if (c == null) {
                    errors.add(label + ": mã bài \"" + (code == null ? "" : InsightJson.truncate(code, 20))
                        + "\" không có trong candidates");
                    continue;
                }
                if (!seen.add(c.code())) {
                    errors.add(label + ": bài " + c.code() + " bị lặp");
                    continue;
                }
                Integer sets = InsightJson.integer(ex, "sets");
                Integer reps = InsightJson.integer(ex, "reps");
                Integer rest = InsightJson.integer(ex, "restSeconds");
                if (sets == null || sets < MIN_SETS || sets > MAX_SETS) {
                    errors.add(label + ", " + c.code() + ": sets phải từ " + MIN_SETS + " đến " + MAX_SETS);
                }
                if (reps == null || reps < MIN_REPS || reps > MAX_REPS) {
                    errors.add(label + ", " + c.code() + ": reps phải từ " + MIN_REPS + " đến " + MAX_REPS);
                }
                if (rest == null || rest < MIN_REST || rest > MAX_REST) {
                    errors.add(label + ", " + c.code() + ": restSeconds phải từ " + MIN_REST + " đến " + MAX_REST);
                }
                if (sets != null && reps != null && rest != null) {
                    items.add(new SuggestedExercise(c.id(), c.name(), mediaUrls.resolve(c.thumbnailUrl()),
                        c.muscleGroup().name(), sets, reps, rest));
                }
            }
            out.add(new SuggestedDay(InsightJson.truncate(dayName, 100), items));
        }
        if (!errors.isEmpty()) {
            return null;
        }
        return new Draft(InsightJson.truncate(name == null ? "Giáo án " + daysPerWeek + " buổi/tuần" : name, 100),
            description == null ? null : InsightJson.truncate(description, 1000),
            rationale == null ? null : InsightJson.truncate(rationale, 600), out);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
