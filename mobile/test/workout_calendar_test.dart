import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/workout/calendar/data/calendar_api.dart';
import 'package:mobile/features/workout/calendar/data/calendar_models.dart';
import 'package:mobile/features/workout/calendar/presentation/month_calendar_page.dart';
import 'package:mobile/features/workout/log/data/log_api.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/log/presentation/log_detail_page.dart';
import 'package:mobile/features/workout/schedule/data/schedule_api.dart';
import 'package:mobile/features/workout/schedule/data/schedule_models.dart';
import 'package:mobile/features/workout/schedule/presentation/schedule_detail_page.dart';
import 'package:mobile/features/workout/schedule/presentation/schedule_week_page.dart';

/// "Hôm nay" cố định (Chủ nhật 29/11/2026) để test không phụ thuộc ngày chạy.
final _fixedToday = DateTime.utc(2026, 11, 29);

class _SignedIn extends AuthController {
  @override
  Future<AuthState> build() async => const Authenticated(
    AuthUser(
      id: 'u1',
      email: 'a@example.com',
      fullName: 'A',
      role: 'USER',
      hasHealthProfile: false,
    ),
  );
}

Map<String, dynamic> _day(
  String date, {
  int log = 0,
  int free = 0,
  int scheduled = 0,
  int completed = 0,
  int cancelled = 0,
}) => {
  'date': date,
  'logCount': log,
  'freeLogCount': free,
  'scheduledCount': scheduled,
  'completedCount': completed,
  'cancelledCount': cancelled,
};

Map<String, dynamic> _streak({
  int current = 0,
  int longest = 0,
  String? last,
  bool active = false,
}) => {
  'current': current,
  'longest': longest,
  'lastWorkoutDate': last,
  'activeToday': active,
};

Map<String, dynamic> _calJson(
  String month, {
  List<Map<String, dynamic>> days = const [],
  Map<String, dynamic>? streak,
  int workoutDays = 0,
  int logCount = 0,
}) {
  final first = DateTime.utc(
    int.parse(month.substring(0, 4)),
    int.parse(month.substring(5)),
    1,
  );
  final last = DateTime.utc(first.year, first.month + 1, 0);
  return {
    'month': month,
    'from': isoDate(first),
    'to': isoDate(last),
    'today': '2026-11-29',
    'days': days,
    'summary': {
      'workoutDays': workoutDays,
      'logCount': logCount,
      'freeLogCount': 0,
      'scheduledCount': 0,
      'completedCount': 0,
      'cancelledCount': 0,
    },
    'streak': streak ?? _streak(),
  };
}

class _FakeCalendarApi implements CalendarApi {
  _FakeCalendarApi([this.respond]);

  Map<String, dynamic> Function(String month)? respond;
  final months = <String>[];

  @override
  Future<WorkoutCalendar> month(String month) async {
    months.add(month);
    return WorkoutCalendar.fromJson(
      respond == null ? _calJson(month) : respond!(month),
    );
  }
}

ScheduleItem _schedule(String id, DateTime date) => ScheduleItem(
  id: id,
  date: date,
  startTime: '18:00',
  status: ScheduleStatus.scheduled,
  workoutDay: const ScheduleDayRef(
    id: 'd1',
    name: 'Buổi A',
    programId: 'p1',
    programName: 'Giáo án A',
    archived: false,
  ),
);

class _FakeScheduleApi implements ScheduleApi {
  _FakeScheduleApi([this.items = const []]);

  final List<ScheduleItem> items;
  final ranges = <String>[];

  @override
  Future<ScheduleList> range(DateTime from, DateTime to) async {
    ranges.add('${isoDate(from)}..${isoDate(to)}');
    return ScheduleList(
      from: from,
      to: to,
      items: items
          .where((s) => !s.date.isBefore(from) && !s.date.isAfter(to))
          .toList(),
    );
  }

  @override
  Future<ScheduleDetail> detail(String id) async => ScheduleDetail(
    item: items.firstWhere((s) => s.id == id),
    exercises: const [],
  );

  @override
  Future<ScheduleDetail> create({
    required String workoutDayId,
    required DateTime date,
    String? startTime,
    String? note,
  }) => throw UnimplementedError();

  @override
  Future<ScheduleDetail> update(
    String id, {
    required DateTime date,
    String? startTime,
    String? note,
    required ScheduleStatus status,
  }) => throw UnimplementedError();
}

LogDetail _log(String id, String day) => LogDetail.fromJson({
  'id': id,
  'scheduleId': null,
  'workoutDate': day,
  'workoutName': 'Chiều tay',
  'programName': null,
  'startedAt': '${day}T11:00:00Z',
  'endedAt': '${day}T11:45:00Z',
  'note': null,
  'exerciseCount': 1,
  'setCount': 1,
  'totalReps': 10,
  'totalVolumeKg': 600.0,
  'revision': 1,
  'free': true,
  'records': <Map<String, dynamic>>[],
  'exercises': [
    {
      'orderNo': 1,
      'exerciseId': 'e1',
      'exerciseName': 'Bench Press',
      'sets': [
        {'setNo': 1, 'reps': 10, 'weightKg': 60.0},
      ],
    },
  ],
});

class _FakeLogApi implements LogApi {
  _FakeLogApi(this.logs);

  final List<LogDetail> logs;
  final queries = <String>[];

  @override
  Future<LogPage> list({
    DateTime? from,
    DateTime? to,
    int page = 0,
    int size = 20,
  }) async {
    queries.add('${isoDate(from!)}..${isoDate(to!)} size=$size');
    final items = logs
        .map((l) => l.summary)
        .where((s) => !s.workoutDate.isBefore(from) && !s.workoutDate.isAfter(to))
        .toList();
    return LogPage(items: items, page: 0, totalItems: items.length, hasNext: false);
  }

  @override
  Future<LogDetail> detail(String id) async =>
      logs.firstWhere((l) => l.summary.id == id);

  @override
  Future<LogDetail> create(Map<String, dynamic> payload) =>
      throw UnimplementedError();

  @override
  Future<LogDetail> update(String id, Map<String, dynamic> payload) =>
      throw UnimplementedError();

  @override
  Future<void> delete(String id, int revision) => throw UnimplementedError();
}

Widget _app(
  Widget home, {
  required _FakeCalendarApi calendar,
  _FakeScheduleApi? schedule,
  _FakeLogApi? log,
}) => ProviderScope(
  overrides: [
    authControllerProvider.overrideWith(_SignedIn.new),
    calendarApiProvider.overrideWithValue(calendar),
    scheduleApiProvider.overrideWithValue(schedule ?? _FakeScheduleApi()),
    logApiProvider.overrideWithValue(log ?? _FakeLogApi(const [])),
  ],
  child: MaterialApp(home: home),
);

MonthCalendarPage _page() => MonthCalendarPage(todayOverride: _fixedToday);

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(900, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

int _count(Finder f) => f.evaluate().length;

Finder _keyStarts(String prefix) => find.byWidgetPredicate(
  (w) => w.key is ValueKey<String> && (w.key! as ValueKey<String>).value.startsWith(prefix),
);

void main() {
  group('Model', () {
    test('Parse đúng shape docs/43 §3', () {
      final cal = WorkoutCalendar.fromJson({
        'month': '2026-11',
        'from': '2026-11-01',
        'to': '2026-11-30',
        'today': '2026-11-29',
        'days': [
          _day('2026-11-03', log: 1, completed: 1),
          _day('2026-11-30', scheduled: 1),
        ],
        'summary': {
          'workoutDays': 1,
          'logCount': 1,
          'freeLogCount': 0,
          'scheduledCount': 1,
          'completedCount': 1,
          'cancelledCount': 0,
        },
        'streak': _streak(longest: 1, last: '2026-11-03'),
      });
      expect(cal.month, '2026-11');
      expect(cal.from, DateTime.utc(2026, 11, 1));
      expect(cal.to, DateTime.utc(2026, 11, 30));
      expect(cal.today, DateTime.utc(2026, 11, 29));
      expect(cal.days, hasLength(2));
      expect(cal.on(DateTime.utc(2026, 11, 3))!.completedCount, 1);
      expect(cal.on(DateTime.utc(2026, 11, 30))!.scheduledCount, 1);
      expect(cal.on(DateTime.utc(2026, 11, 4)), isNull);
      expect(cal.summary.workoutDays, 1);
      expect(cal.summary.scheduledCount, 1);
      expect(cal.streak.current, 0);
      expect(cal.streak.longest, 1);
      expect(cal.streak.lastWorkoutDate, DateTime.utc(2026, 11, 3));
      expect(cal.streak.activeToday, isFalse);
    });

    test('Streak.tryFromJson: thiếu/sai kiểu → null, lastWorkoutDate null parse được', () {
      expect(Streak.tryFromJson(null), isNull);
      expect(Streak.tryFromJson('x'), isNull);
      final s = Streak.tryFromJson(_streak())!;
      expect(s.lastWorkoutDate, isNull);
      expect(s.current, 0);
    });
  });

  group('Lịch tháng', () {
    testWidgets('Tháng 11/2026: ngày 1 là Chủ nhật → 6 ô đệm đầu, 6 ô đệm cuối', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeCalendarApi();
      await tester.pumpWidget(_app(_page(), calendar: api));
      await tester.pumpAndSettle();

      expect(api.months, ['2026-11']);
      expect(find.text('Tháng 11/2026'), findsOneWidget);
      for (final l in ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN']) {
        expect(find.text(l), findsOneWidget);
      }
      expect(_count(_keyStarts('cal-pad-lead-')), 6);
      expect(_count(_keyStarts('cal-pad-trail-')), 6);
      expect(_count(_keyStarts('cal-2026-11-')), 30);
      // Ngày 1 (CN) ở cột cuối của hàng đầu; ngày 2 (T2) xuống hàng sau, cột đầu.
      final d1 = tester.getTopLeft(find.byKey(const Key('cal-2026-11-01')));
      final d2 = tester.getTopLeft(find.byKey(const Key('cal-2026-11-02')));
      expect(d1.dx, greaterThan(d2.dx));
      expect(d2.dy, greaterThan(d1.dy));
    });

    testWidgets('Đổi tháng gọi đúng month; nút về tháng này ẩn ở tháng hiện tại', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeCalendarApi();
      await tester.pumpWidget(_app(_page(), calendar: api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('month-today')), findsNothing);

      await tester.tap(find.byKey(const Key('month-prev')));
      await tester.pumpAndSettle();
      expect(api.months.last, '2026-10');
      expect(find.text('Tháng 10/2026'), findsOneWidget);
      expect(find.byKey(const Key('month-today')), findsOneWidget);

      await tester.tap(find.byKey(const Key('month-today')));
      await tester.pumpAndSettle();
      expect(find.text('Tháng 11/2026'), findsOneWidget);
      expect(find.byKey(const Key('month-today')), findsNothing);

      await tester.tap(find.byKey(const Key('month-next')));
      await tester.pumpAndSettle();
      expect(api.months.last, '2026-12');
      expect(find.text('Tháng 12/2026'), findsOneWidget);
      expect(find.byKey(const Key('month-today')), findsOneWidget);

      // Qua năm: tháng 12 → tháng 1 năm sau.
      await tester.tap(find.byKey(const Key('month-next')));
      await tester.pumpAndSettle();
      expect(api.months.last, '2027-01');
    });

    testWidgets('Đánh dấu ô: đã tập, số buổi, chấm còn lịch, hôm nay; tóm tắt tháng', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeCalendarApi(
        (m) => _calJson(
          m,
          days: [
            _day('2026-11-03', log: 1, completed: 1),
            _day('2026-11-05', log: 2, free: 1, completed: 1),
            _day('2026-11-10', cancelled: 1),
            _day('2026-11-30', scheduled: 1),
          ],
          workoutDays: 2,
          logCount: 3,
        ),
      );
      await tester.pumpWidget(_app(_page(), calendar: api));
      await tester.pumpAndSettle();

      expect(find.text('2 ngày tập · 3 buổi'), findsOneWidget);
      // Có số buổi chỉ khi > 1.
      expect(find.byKey(const Key('cal-count-2026-11-05')), findsOneWidget);
      expect(find.text('x2'), findsOneWidget);
      expect(find.byKey(const Key('cal-count-2026-11-03')), findsNothing);
      // Chấm chờ chỉ khi scheduledCount > 0; ngày chỉ có lịch hủy không đánh dấu.
      expect(find.byKey(const Key('cal-dot-2026-11-30')), findsOneWidget);
      expect(find.byKey(const Key('cal-dot-2026-11-10')), findsNothing);
      expect(_count(_keyStarts('cal-dot-')), 1);

      Decoration? deco(String d) => tester
          .widget<Container>(
            find.descendant(
              of: find.byKey(Key('cal-$d')),
              matching: find.byType(Container),
            ).first,
          )
          .decoration;
      expect((deco('2026-11-03') as BoxDecoration).color, isNotNull);
      expect((deco('2026-11-04') as BoxDecoration).color, isNull);
      expect((deco('2026-11-10') as BoxDecoration).color, isNull);
      // Hôm nay (server today) có viền, ngày khác thì không.
      expect((deco('2026-11-29') as BoxDecoration).border, isNotNull);
      expect((deco('2026-11-28') as BoxDecoration).border, isNull);
    });

    group('Thẻ chuỗi', () {
      Future<void> pumpStreak(WidgetTester tester, Map<String, dynamic> s) async {
        _tall(tester);
        final api = _FakeCalendarApi((m) => _calJson(m, streak: s));
        await tester.pumpWidget(_app(_page(), calendar: api));
        await tester.pumpAndSettle();
      }

      testWidgets('current > 0 và đã tập hôm nay: không nhắc giữ chuỗi', (tester) async {
        await pumpStreak(
          tester,
          _streak(current: 3, longest: 7, last: '2026-11-29', active: true),
        );
        expect(find.byKey(const Key('streak-card')), findsOneWidget);
        expect(find.text('3 ngày liên tiếp'), findsOneWidget);
        expect(find.text('Dài nhất: 7 ngày'), findsOneWidget);
        expect(find.text('Tập hôm nay để giữ chuỗi'), findsNothing);
        expect(find.text('Bắt đầu chuỗi mới hôm nay'), findsNothing);
      });

      testWidgets('current > 0 nhưng chưa tập hôm nay: nhắc giữ chuỗi', (tester) async {
        await pumpStreak(
          tester,
          _streak(current: 2, longest: 2, last: '2026-11-28'),
        );
        expect(find.text('2 ngày liên tiếp'), findsOneWidget);
        expect(find.text('Tập hôm nay để giữ chuỗi'), findsOneWidget);
        expect(find.text('Bắt đầu chuỗi mới hôm nay'), findsNothing);
      });

      testWidgets('current = 0: mời bắt đầu chuỗi mới', (tester) async {
        await pumpStreak(tester, _streak(longest: 4, last: '2026-11-20'));
        expect(find.text('0 ngày liên tiếp'), findsOneWidget);
        expect(find.text('Dài nhất: 4 ngày'), findsOneWidget);
        expect(find.text('Bắt đầu chuỗi mới hôm nay'), findsOneWidget);
        expect(find.text('Tập hôm nay để giữ chuỗi'), findsNothing);
      });
    });

    testWidgets('Lỗi tải: hiện thử lại và tải lại được', (tester) async {
      _tall(tester);
      var fail = true;
      final api = _FakeCalendarApi((m) {
        if (fail) throw Exception('mất mạng');
        return _calJson(m);
      });
      await tester.pumpWidget(_app(_page(), calendar: api));
      await tester.pumpAndSettle();
      expect(find.text('Thử lại'), findsOneWidget);
      expect(find.byKey(const Key('streak-card')), findsNothing);

      fail = false;
      await tester.tap(find.text('Thử lại'));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('streak-card')), findsOneWidget);
    });

    testWidgets('Chạm ngày: bottom sheet liệt kê lịch và log; chạm log mở chi tiết, về thì tải lại tháng', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeCalendarApi(
        (m) => _calJson(
          m,
          days: [_day('2026-11-03', log: 1, free: 1, scheduled: 1, completed: 0)],
          workoutDays: 1,
          logCount: 1,
        ),
      );
      final schedule = _FakeScheduleApi([
        _schedule('s1', DateTime.utc(2026, 11, 3)),
        _schedule('s2', DateTime.utc(2026, 11, 4)),
      ]);
      final log = _FakeLogApi([_log('l1', '2026-11-03'), _log('l2', '2026-11-04')]);
      await tester.pumpWidget(
        _app(_page(), calendar: api, schedule: schedule, log: log),
      );
      await tester.pumpAndSettle();
      expect(api.months, ['2026-11']);

      await tester.tap(find.byKey(const Key('cal-2026-11-03')));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('day-sheet')), findsOneWidget);
      expect(schedule.ranges, ['2026-11-03..2026-11-03']);
      expect(log.queries, ['2026-11-03..2026-11-03 size=50']);
      expect(find.byKey(const Key('schedule-s1')), findsOneWidget);
      expect(find.byKey(const Key('schedule-s2')), findsNothing);
      expect(find.byKey(const Key('day-log-l1')), findsOneWidget);
      expect(find.byKey(const Key('day-log-l2')), findsNothing);
      expect(find.text('Đã qua'), findsOneWidget);

      await tester.tap(find.byKey(const Key('day-log-l1')));
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsOneWidget);

      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsNothing);
      expect(api.months.length, greaterThan(1));
      expect(api.months.last, '2026-11');
    });

    testWidgets('Chạm lịch trong sheet mở chi tiết lịch', (tester) async {
      _tall(tester);
      final api = _FakeCalendarApi();
      final schedule = _FakeScheduleApi([_schedule('s1', DateTime.utc(2026, 11, 3))]);
      await tester.pumpWidget(_app(_page(), calendar: api, schedule: schedule));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('cal-2026-11-03')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('schedule-s1')));
      await tester.pumpAndSettle();
      expect(find.byType(ScheduleDetailPage), findsOneWidget);
    });

    testWidgets('Ngày trống: sheet báo chưa có gì', (tester) async {
      _tall(tester);
      await tester.pumpWidget(_app(_page(), calendar: _FakeCalendarApi()));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('cal-2026-11-12')));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('day-sheet-empty')), findsOneWidget);
    });
  });

  testWidgets('Nút open-month trên tab Lịch tập mở lịch tháng', (tester) async {
    _tall(tester);
    final api = _FakeCalendarApi();
    await tester.pumpWidget(_app(const ScheduleWeekPage(), calendar: api));
    await tester.pumpAndSettle();
    expect(find.byType(MonthCalendarPage), findsNothing);

    await tester.tap(find.byKey(const Key('open-month')));
    await tester.pumpAndSettle();
    expect(find.byType(MonthCalendarPage), findsOneWidget);
    expect(find.byKey(const Key('streak-card')), findsOneWidget);
    expect(api.months, hasLength(1));
  });
}
