import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/workout/log/data/log_api.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/log/presentation/log_detail_page.dart';
import 'package:mobile/features/workout/log/presentation/log_format.dart';
import 'package:mobile/features/workout/log/presentation/log_history_page.dart';
import 'package:mobile/features/workout/program/data/program_models.dart';
import 'package:mobile/features/workout/schedule/data/schedule_api.dart';
import 'package:mobile/features/workout/schedule/data/schedule_models.dart';
import 'package:mobile/features/workout/schedule/presentation/schedule_detail_page.dart';
import 'package:mobile/features/workout/session/application/session_draft.dart';
import 'package:mobile/features/workout/session/data/session_api.dart';

import 'workout_session_support.dart';

const _exercises = [
  ProgramExercise(
    id: 'we1',
    orderNo: 1,
    exerciseId: 'e1',
    exerciseName: 'Goblet Squat',
    exerciseActive: true,
    targetSets: 2,
    targetReps: 10,
    restSeconds: 90,
    targetWeightKg: 20,
  ),
];

ScheduleDetail _schedule({
  DateTime? date,
  ScheduleStatus status = ScheduleStatus.planned,
  String? logId,
}) => ScheduleDetail(
  item: ScheduleItem(
    id: 's1',
    date: date ?? today(),
    startTime: '18:00',
    status: status,
    workoutDay: const ScheduleDayRef(
      id: 'd1',
      name: 'Buổi A',
      programId: 'p1',
      programName: 'Giáo án A',
      archived: false,
    ),
    workoutLogId: logId,
  ),
  exercises: _exercises,
);

LogSummary _summary(int i) => LogSummary.fromJson({
  'id': 'l$i',
  'title': 'Buổi $i',
  'completedAt': '2026-11-0${i + 1}T11:00:00Z',
  'durationSeconds': 2700,
  'totalVolumeKg': 1000,
  'completedSets': 4,
  'plannedSets': 5,
  'prCount': i,
});

class _FakeLogApi implements LogApi {
  final pages = <int>[];
  int? failPage;

  @override
  Future<LogDetail> detail(String id) async => LogDetail.fromJson(finishedJson());

  @override
  Future<LogPage> list({
    DateTime? from,
    DateTime? to,
    int page = 0,
    int size = 20,
  }) async {
    pages.add(page);
    if (page == failPage) {
      failPage = null;
      throw const NetworkException();
    }
    final items = [for (var i = page * 2; i < page * 2 + 2; i++) _summary(i)];
    return LogPage(items: items, page: page, totalItems: 5, hasNext: page < 2);
  }
}

class _FakeScheduleApi implements ScheduleApi {
  _FakeScheduleApi(this.current);

  ScheduleDetail current;
  final cancelled = <String>[];

  @override
  Future<ScheduleDetail> detail(String id) async => current;

  @override
  Future<ScheduleList> range(DateTime from, DateTime to) =>
      throw UnimplementedError();

  @override
  Future<ScheduleDetail> create({
    String? workoutProgramId,
    required String workoutDayId,
    required DateTime date,
    String? startTime,
    String? title,
    String? note,
  }) => throw UnimplementedError();

  @override
  Future<int> generate({
    required String workoutProgramId,
    required DateTime startDate,
    required int weeks,
    required List<int> weekdays,
    String? startTime,
  }) => throw UnimplementedError();

  @override
  Future<ScheduleDetail> update(
    String id, {
    required DateTime date,
    String? startTime,
    String? note,
  }) => throw UnimplementedError();

  @override
  Future<void> cancel(String id, {String? reason}) async => cancelled.add(id);
}

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(1200, 6000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

Widget _app(
  Widget home, {
  _FakeLogApi? logApi,
  required _FakeScheduleApi scheduleApi,
  FakeSessionApi? sessionApi,
}) => ProviderScope(
  overrides: [
    authControllerProvider.overrideWith(SignedIn.new),
    logApiProvider.overrideWithValue(logApi ?? _FakeLogApi()),
    scheduleApiProvider.overrideWithValue(scheduleApi),
    sessionApiProvider.overrideWithValue(sessionApi ?? FakeSessionApi()),
    sessionDraftStoreProvider.overrideWithValue(MemoryDraftStore()),
  ],
  child: MaterialApp(home: home),
);

void main() {
  group('Định dạng', () {
    test('kg và thời lượng', () {
      expect(kgText(20), '20');
      expect(kgText(22.5), '22,5');
      expect(durationText(3120), '52 phút');
      expect(durationText(3720), '1 giờ 2 phút');
      expect(clockText(83), '01:23');
      expect(clockText(3725), '1:02:05');
    });

    test('PR chỉ có huy hiệu khi có mức cũ (D6)', () {
      final first = LogDetail.fromJson(finishedJson(previous: null));
      expect(first.records, hasLength(1));
      expect(first.badgeRecords, isEmpty);
      expect(LogDetail.fromJson(finishedJson()).badgeRecords, hasLength(1));
    });
  });

  group('Lịch và kết quả', () {
    testWidgets('Lịch tương lai: chưa cho bắt đầu', (tester) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(
          const ScheduleDetailPage(id: 's1'),
          scheduleApi: _FakeScheduleApi(_schedule(date: addDays(today(), 1))),
        ),
      );
      await tester.pumpAndSettle();
      final button = tester.widget<ButtonStyleButton>(
        find.byKey(const Key('schedule-start-log')),
      );
      expect(button.onPressed, isNull);
      expect(find.text('Chưa tới ngày tập'), findsOneWidget);
    });

    testWidgets('Lịch MISSED: báo bỏ lỡ, không có nút bắt đầu', (tester) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(
          const ScheduleDetailPage(id: 's1'),
          scheduleApi: _FakeScheduleApi(
            _schedule(date: addDays(today(), -2), status: ScheduleStatus.missed),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('schedule-start-log')), findsNothing);
      expect(find.textContaining('bị tính là bỏ lỡ'), findsOneWidget);
    });

    testWidgets('Hủy lịch gọi DELETE', (tester) async {
      _tall(tester);
      final api = _FakeScheduleApi(_schedule());
      await tester.pumpWidget(
        _app(const ScheduleDetailPage(id: 's1'), scheduleApi: api),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('schedule-cancel')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('schedule-cancel-confirm')));
      await tester.pumpAndSettle();
      expect(api.cancelled, ['s1']);
    });

    testWidgets('Lịch đã tập: mở kết quả', (tester) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(
          const ScheduleDetailPage(id: 's1'),
          scheduleApi: _FakeScheduleApi(
            _schedule(status: ScheduleStatus.completed, logId: 'l1'),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('schedule-start-log')), findsNothing);
      await tester.tap(find.byKey(const Key('schedule-view-log')));
      await tester.pumpAndSettle();
      expect(find.text('Khối lượng: 5.400 kg'), findsOneWidget);
    });

    testWidgets('Chi tiết dùng tên snapshot, hiệp chưa xong có đánh dấu riêng', (
      tester,
    ) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(
          const LogDetailPage(id: 'l1'),
          scheduleApi: _FakeScheduleApi(_schedule()),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('1. Đẩy ngực (tên lúc ghi)'), findsOneWidget);
      expect(find.textContaining('Hiệp 2: 8 lần · 42,5 kg'), findsOneWidget);
      expect(find.byKey(const Key('log-pr-card')), findsOneWidget);
      expect(find.textContaining('Kcal ước tính: ~312'), findsOneWidget);
    });

    testWidgets('Lịch sử: tải thêm; lỗi trang sau giữ các mục đã có', (
      tester,
    ) async {
      _tall(tester);
      final logApi = _FakeLogApi()..failPage = 1;
      await tester.pumpWidget(
        _app(
          const LogHistoryPage(),
          logApi: logApi,
          scheduleApi: _FakeScheduleApi(_schedule()),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Buổi 0'), findsOneWidget);
      expect(find.text('Buổi 1'), findsOneWidget);

      await tester.tap(find.byKey(const Key('history-more')));
      await tester.pumpAndSettle();
      expect(find.text('Buổi 1'), findsOneWidget);
      expect(find.text('Thử lại'), findsOneWidget);

      await tester.tap(find.text('Thử lại'));
      await tester.pumpAndSettle();
      expect(find.text('Buổi 3'), findsOneWidget);
      expect(logApi.pages, [0, 1, 1]);
    });
  });
}
