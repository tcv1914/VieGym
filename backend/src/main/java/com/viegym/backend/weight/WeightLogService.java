package com.viegym.backend.weight;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.health.HealthProfileService;
import com.viegym.backend.health.dto.HealthDtos.Metrics;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.weight.WeightLogDtos.Direction;
import com.viegym.backend.weight.WeightLogDtos.PutResult;
import com.viegym.backend.weight.WeightLogDtos.PutWeightLogRequest;
import com.viegym.backend.weight.WeightLogDtos.PutWeightLogResponse;
import com.viegym.backend.weight.WeightLogDtos.Trend;
import com.viegym.backend.weight.WeightLogDtos.TrendPoint;
import com.viegym.backend.weight.WeightLogDtos.WeightLogItem;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nhật ký cân nặng (API_specs §3, database.md §5.3). Log có ngày mới nhất là nguồn của
 * {@code HealthProfile.currentWeightKg}: ghi/xóa nó thì đồng bộ profile + tính lại BMI/BMR/TDEE trong cùng
 * giao dịch; sửa log cũ chỉ đổi lịch sử/trend. NutritionTarget không bao giờ đổi ở đây.
 */
@Service
public class WeightLogService {
    static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    static final Set<Integer> TREND_DAYS = Set.of(7, 14, 30);

    private final WeightLogStore store;
    private final UserRepository userRepository;
    private final HealthProfileService healthProfileService;
    private final Clock clock;

    public WeightLogService(WeightLogStore store, UserRepository userRepository,
                            HealthProfileService healthProfileService, Clock clock) {
        this.store = store;
        this.userRepository = userRepository;
        this.healthProfileService = healthProfileService;
        this.clock = clock;
    }

    /** {@code sort}: {@code loggedDate,desc} (mặc định) hoặc {@code loggedDate,asc}. */
    @Transactional(readOnly = true)
    public PageResponse<WeightLogItem> list(UUID userId, LocalDate from, LocalDate to, Integer page, Integer size,
                                            String sort) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.validation("from", "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        }
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_PAGE_SIZE : size;
        if (p < 0) {
            throw ApiException.validation("page", "page phải ≥ 0");
        }
        if (s < 1 || s > MAX_PAGE_SIZE) {
            throw ApiException.validation("size", "size từ 1 đến " + MAX_PAGE_SIZE);
        }
        boolean ascending = switch (sort == null ? "loggedDate,desc" : sort.strip()) {
            case "loggedDate,desc", "loggedDate,DESC" -> false;
            case "loggedDate,asc", "loggedDate,ASC" -> true;
            default -> throw ApiException.validation("sort", "sort chỉ nhận loggedDate,desc hoặc loggedDate,asc");
        };
        long total = store.count(userId, from, to);
        List<WeightLogItem> content = store.page(userId, from, to, ascending, s, (long) p * s).stream()
            .map(WeightLogItem::of).toList();
        int totalPages = (int) ((total + s - 1) / s);
        return new PageResponse<>(content, p, s, total, totalPages, p + 1 < totalPages);
    }

    @Transactional
    public PutResult put(UUID userId, LocalDate loggedDate, PutWeightLogRequest request) {
        User user = lockUser(userId);
        checkDate(loggedDate, today(user));
        WeightLogStore.Upserted up = store.upsert(userId, loggedDate, request.weightKg(), request.note());

        Metrics metrics = null;
        Optional<WeightLogStore.Row> latest = store.latest(userId);
        if (latest.isPresent() && latest.get().loggedDate().equals(loggedDate)) {
            HealthProfile profile = healthProfileService.syncLatestWeight(user, up.row().weightKg());
            metrics = profile == null ? null : Metrics.of(profile);
        }
        return new PutResult(new PutWeightLogResponse(WeightLogItem.of(up.row()), metrics != null, metrics, metrics != null),
            up.created());
    }

    /**
     * Xóa log của một ngày (404 nếu không có). Nếu đó là log mới nhất và còn log khác, profile đồng bộ theo
     * log mới nhất còn lại; xóa hết thì profile giữ cân nặng hiện có.
     */
    @Transactional
    public void delete(UUID userId, LocalDate loggedDate) {
        User user = lockUser(userId);
        boolean wasLatest = store.latest(userId).map(r -> r.loggedDate().equals(loggedDate)).orElse(false);
        if (!store.delete(userId, loggedDate)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy bản ghi cân nặng");
        }
        if (wasLatest) {
            store.latest(userId).ifPresent(r -> healthProfileService.syncLatestWeight(user, r.weightKg()));
        }
    }

    /** Cửa sổ {@code days} ngày kết thúc hôm nay (timezone user), tính cả hai đầu. */
    @Transactional(readOnly = true)
    public Trend trend(UUID userId, Integer days) {
        int d = days == null ? 30 : days;
        if (!TREND_DAYS.contains(d)) {
            throw ApiException.validation("days", "days chỉ nhận 7, 14 hoặc 30");
        }
        LocalDate to = today(user(userId));
        LocalDate from = to.minusDays(d - 1L);
        List<TrendPoint> points = store.range(userId, from, to).stream()
            .map(r -> new TrendPoint(r.loggedDate(), r.weightKg())).toList();
        BigDecimal start = points.isEmpty() ? null : points.get(0).weightKg();
        BigDecimal current = points.isEmpty() ? null : points.get(points.size() - 1).weightKg();
        boolean sufficient = points.size() >= 2;
        BigDecimal change = sufficient ? current.subtract(start) : null;
        return new Trend(d, from, to, start, current, change, sufficient ? direction(change) : null, sufficient,
            points);
    }

    public static Direction direction(BigDecimal change) {
        return switch (change.signum()) {
            case 1 -> Direction.UP;
            case -1 -> Direction.DOWN;
            default -> Direction.STABLE;
        };
    }

    private static void checkDate(LocalDate loggedDate, LocalDate today) {
        if (loggedDate.isAfter(today)) {
            throw ApiException.validation("loggedDate", "Không ghi cân nặng cho ngày trong tương lai");
        }
        if (loggedDate.isBefore(MIN_DATE)) {
            throw ApiException.validation("loggedDate", "Ngày không hợp lệ");
        }
    }

    private User lockUser(UUID userId) {
        return userRepository.findForUpdate(userId).orElseThrow(WeightLogService::userNotFound);
    }

    private User user(UUID userId) {
        return userRepository.findById(userId).orElseThrow(WeightLogService::userNotFound);
    }

    private LocalDate today(User user) {
        return LocalDate.now(clock.withZone(ZoneId.of(user.getTimezone())));
    }

    private static ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy tài khoản");
    }
}
