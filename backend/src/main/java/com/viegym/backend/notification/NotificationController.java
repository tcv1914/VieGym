package com.viegym.backend.notification;

import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.security.AuthenticatedUser;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
@Transactional
public class NotificationController {
    private final JdbcTemplate db;
    private final Clock clock;

    public NotificationController(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public record Preferences(boolean workoutEnabled, boolean mealEnabled, boolean weightEnabled,
                              boolean recommendationEnabled, boolean weeklyReviewEnabled,
                              LocalTime quietHoursStart, LocalTime quietHoursEnd, String timezone) {
        boolean quiet(LocalTime t) {
            return quietHoursStart.isBefore(quietHoursEnd)
                ? !t.isBefore(quietHoursStart) && t.isBefore(quietHoursEnd)
                : !quietHoursStart.equals(quietHoursEnd) && (!t.isBefore(quietHoursStart) || t.isBefore(quietHoursEnd));
        }
    }

    @GetMapping("/preferences")
    public Preferences preferences(@AuthenticationPrincipal AuthenticatedUser user) {
        db.update("""
            INSERT INTO notification_preferences(user_id,timezone)
            SELECT id,timezone FROM users WHERE id=? ON CONFLICT(user_id) DO NOTHING
            """, user.userId());
        return db.queryForObject("SELECT * FROM notification_preferences WHERE user_id=? FOR UPDATE",
            (r,i) -> new Preferences(r.getBoolean("workout_enabled"), r.getBoolean("meal_enabled"),
                r.getBoolean("weight_enabled"), r.getBoolean("recommendation_enabled"),
                r.getBoolean("weekly_review_enabled"), r.getObject("quiet_hours_start", LocalTime.class),
                r.getObject("quiet_hours_end", LocalTime.class), r.getString("timezone")), user.userId());
    }

    @PutMapping("/preferences")
    public Preferences save(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody Preferences p) {
        if (p.timezone == null || p.timezone.length() > 50 || !ZoneId.getAvailableZoneIds().contains(p.timezone)
                || p.quietHoursStart == null || p.quietHoursEnd == null) {
            throw ApiException.validation("preferences", "Kiểm tra múi giờ và giờ yên lặng");
        }
        preferences(user);
        db.update("""
            UPDATE notification_preferences SET workout_enabled=?,meal_enabled=?,weight_enabled=?,
              recommendation_enabled=?,weekly_review_enabled=?,quiet_hours_start=?,quiet_hours_end=?,
              timezone=?,updated_at=now() WHERE user_id=?
            """, p.workoutEnabled,p.mealEnabled,p.weightEnabled,p.recommendationEnabled,p.weeklyReviewEnabled,
            p.quietHoursStart,p.quietHoursEnd,p.timezone,user.userId());
        refresh(user.userId(), p);
        return p;
    }

    private void refresh(UUID uid, Preferences p) {
        // Ngày nhắc theo múi giờ tài khoản (users.timezone) như lịch tập; timezone trong cài đặt thông báo chỉ để lưu.
        var zone = ZoneId.of(db.queryForObject("SELECT timezone FROM users WHERE id=?", String.class, uid));
        var now = ZonedDateTime.now(clock.withZone(zone));
        var day = now.toLocalDate();
        var dayStart = day.atStartOfDay(now.getZone()).toOffsetDateTime();
        // Chỉ hủy để xếp lại những thông báo thuộc lần làm mới này: khóa mang ngày hôm nay
        // (water:/schedule:/week:<ngày>) hoặc kỷ lục lập hôm nay. Thông báo sinh cho ngày trước mà giờ yên lặng
        // đã dời sang hôm nay (vd. kỷ lục 22:30, tổng kết tuần Chủ nhật 20:00 → 07:00 hôm sau) giữ nguyên,
        // vì lần làm mới hôm nay không sinh lại chúng; chỉ hủy khi người dùng đã tắt loại nhắc đó.
        db.update("""
            UPDATE notifications SET status='CANCELLED', updated_at=now()
            WHERE user_id=? AND status='SCHEDULED' AND type IN ('WORKOUT_REMINDER','HYDRATION','PROGRESS')
              AND deleted_at IS NULL AND scheduled_at>=?
              AND (dedupe_key LIKE '%:' || ?
                OR dedupe_key IN (SELECT 'pr:' || workout_log_id FROM personal_records
                                  WHERE user_id=? AND achieved_at>=?)
                OR (NOT ? AND (type='WORKOUT_REMINDER' OR dedupe_key LIKE 'pr:%'))
                OR (NOT ? AND type='HYDRATION')
                OR (NOT ? AND dedupe_key LIKE 'week:%'))
            """, uid,dayStart,day.toString(),uid,dayStart,p.workoutEnabled,p.mealEnabled,p.weeklyReviewEnabled);
        if (p.mealEnabled) {
            schedule(uid,p,"HYDRATION","Đến giờ uống nước","Bạn nhớ uống nước nhé!",
                day.atTime(10,0).atZone(now.getZone()),"water:"+day,null);
        }
        if (p.workoutEnabled) {
            db.query("""
                SELECT id,scheduled_time FROM workout_schedules WHERE user_id=? AND scheduled_date=? AND status='PLANNED'
                """, (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                var id = r.getObject("id",UUID.class);
                var time = r.getObject("scheduled_time",LocalTime.class);
                var at = day.atTime(time == null ? LocalTime.of(18,0) : time).atZone(now.getZone()).minusHours(1);
                if (at.toLocalDate().equals(day) && (time == null || time.isAfter(now.toLocalTime()))) {
                    // Rơi vào giờ yên lặng thì dời tới hết giờ yên lặng, nhưng không muộn hơn giờ tập.
                    schedule(uid,p,"WORKOUT_REMINDER","Lịch tập hôm nay","Bạn có buổi tập sắp tới.",
                        at,"schedule:"+id+":"+day,"/workout/schedule/"+id,at.plusHours(1));
                }
            },uid,day);
        }
        if (p.weeklyReviewEnabled && day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            schedule(uid,p,"PROGRESS","Tổng kết tuần","Xem lại tiến độ tập luyện tuần này.",
                day.atTime(20,0).atZone(now.getZone()),"week:"+day,null);
        }
        if (p.workoutEnabled) {
            db.query("""
                SELECT workout_log_id,max(achieved_at) AS achieved FROM personal_records
                WHERE user_id=? AND achieved_at>=? GROUP BY workout_log_id
                """, (org.springframework.jdbc.core.RowCallbackHandler) r -> {
                schedule(uid,p,"PROGRESS","Kỷ lục mới","Bạn vừa lập kỷ lục trong buổi tập!",
                    r.getTimestamp("achieved").toInstant().atZone(now.getZone()),"pr:"+r.getString(1),null);
            },uid,day.atStartOfDay(now.getZone()).toOffsetDateTime());
        }
        db.update("""
            UPDATE notifications SET status='SENT',sent_at=?,updated_at=now()
            WHERE user_id=? AND status='SCHEDULED' AND scheduled_at<=? AND deleted_at IS NULL
            """,now.toOffsetDateTime(),uid,now.toOffsetDateTime());
    }

    private void schedule(UUID uid, Preferences p, String type, String title, String content,
                          ZonedDateTime at, String key, String route) {
        schedule(uid,p,type,title,content,at,key,route,null);
    }

    /** Giờ yên lặng: dời tới hết khoảng yên lặng; quá {@code notAfter} (nếu có) thì bỏ. */
    private void schedule(UUID uid, Preferences p, String type, String title, String content,
                          ZonedDateTime at, String key, String route, ZonedDateTime notAfter) {
        if (p.quiet(at.toLocalTime())) {
            var end = at.with(p.quietHoursEnd);
            at = end.isAfter(at) ? end : end.plusDays(1);
            if (notAfter != null && at.isAfter(notAfter)) return;
        }
        db.update("""
            INSERT INTO notifications(user_id,type,title,content,status,scheduled_at,dedupe_key,payload)
            VALUES(?,?,?,?,'SCHEDULED',?,?,jsonb_strip_nulls(jsonb_build_object('route',?::text)))
            ON CONFLICT(user_id,dedupe_key) DO UPDATE SET scheduled_at=excluded.scheduled_at,
              status='SCHEDULED',updated_at=now()
            WHERE notifications.status='CANCELLED' AND notifications.deleted_at IS NULL
            """,uid,type,title,content,at.toOffsetDateTime(),key,route);
    }

    public record Item(UUID id,String type,String title,String content,String status,Instant scheduledAt,
                       Instant sentAt,Instant readAt,Map<String,String> payload,Instant createdAt) {}

    private static final org.springframework.jdbc.core.RowMapper<Item> ITEM = (r,i) -> {
        var route = r.getString("route");
        var sent = r.getTimestamp("sent_at");
        var read = r.getTimestamp("read_at");
        return new Item(r.getObject("id",UUID.class),r.getString("type"),r.getString("title"),
            r.getString("content"),r.getString("status"),r.getTimestamp("scheduled_at").toInstant(),
            sent == null ? null : sent.toInstant(),read == null ? null : read.toInstant(),
            route == null ? Map.of() : Map.of("route",route),r.getTimestamp("created_at").toInstant());
    };

    private int unread(UUID uid) {
        return db.queryForObject("SELECT count(*) FROM notifications WHERE user_id=? AND deleted_at IS NULL AND status='SENT'",
            Integer.class,uid);
    }

    @GetMapping
    public Map<String,Object> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="30") int size,
            @RequestParam(required=false) String status,@RequestParam(required=false) String type) {
        if (page<0 || size<1 || size>100) throw ApiException.validation("page","Phân trang không hợp lệ");
        var uid = user.userId();
        refresh(uid,preferences(user));
        var items = db.query("""
            SELECT *,payload->>'route' AS route FROM notifications WHERE user_id=? AND deleted_at IS NULL
              AND ((?::text IS NULL AND status IN ('SENT','READ','SCHEDULED')) OR status=?)
              AND type=coalesce(?,type)
            ORDER BY scheduled_at DESC,id LIMIT ? OFFSET ?
            """,ITEM,uid,status,status,type,size,(long)page*size);
        return Map.of("items",items,"page",page,"unreadCount",unread(uid));
    }

    private ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND,"NOT_FOUND","Không tìm thấy thông báo");
    }

    @PostMapping("/{id}/read")
    public Item read(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID id) {
        return db.query("""
            UPDATE notifications SET status='READ',read_at=coalesce(read_at,now()),updated_at=now()
            WHERE user_id=? AND id=? AND deleted_at IS NULL AND status IN ('SENT','READ')
            RETURNING *,payload->>'route' AS route
            """,ITEM,user.userId(),id).stream().findFirst().orElseThrow(this::missing);
    }

    @PostMapping("/read-all")
    public Map<String,Integer> readAll(@AuthenticationPrincipal AuthenticatedUser user) {
        int count = db.update("""
            UPDATE notifications SET status='READ',read_at=now(),updated_at=now()
            WHERE user_id=? AND deleted_at IS NULL AND status='SENT'
            """,user.userId());
        return Map.of("updatedCount",count,"unreadCount",unread(user.userId()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user,@PathVariable UUID id) {
        if (db.update("UPDATE notifications SET deleted_at=coalesce(deleted_at,now()) WHERE user_id=? AND id=?",
                user.userId(),id)==0) throw missing();
    }
}
