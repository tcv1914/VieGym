import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/core/theme/app_theme.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/workout/log/data/log_api.dart';
import 'package:mobile/features/workout/program/data/program_models.dart';
import 'package:mobile/features/workout/schedule/application/schedule_plan.dart';
import 'package:mobile/features/workout/schedule/data/schedule_api.dart';
import 'package:mobile/features/workout/schedule/data/schedule_models.dart';
import 'package:mobile/features/workout/schedule/presentation/schedule_detail_page.dart';
import 'package:mobile/features/workout/session/application/session_controller.dart';
import 'package:mobile/features/workout/session/application/session_draft.dart';
import 'package:mobile/features/workout/session/data/session_api.dart';
import 'package:mobile/features/workout/session/data/session_models.dart';
import 'package:mobile/features/workout/session/presentation/live_session_page.dart';

import 'workout_session_support.dart';

class _Schedule implements ScheduleApi {
  @override
  Future<ScheduleDetail> detail(String id) async => ScheduleDetail(
    item: ScheduleItem(
      id: 's1',
      date: today(),
      startTime: '18:00',
      status: ScheduleStatus.planned,
      workoutDay: const ScheduleDayRef(
        id: 'd1',
        name: 'Push A',
        programId: 'p1',
        programName: 'Giáo án',
        archived: false,
      ),
    ),
    exercises: const [
      ProgramExercise(
        id: 'we1',
        orderNo: 1,
        exerciseId: 'e1',
        exerciseName: 'Bench Press',
        exerciseActive: true,
        targetSets: 2,
        targetReps: 10,
        restSeconds: 90,
      ),
    ],
  );

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _Log implements LogApi {
  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(1200, 6000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

List<Override> _overrides(FakeSessionApi api, MemoryDraftStore store) => [
  authControllerProvider.overrideWith(SignedIn.new),
  sessionApiProvider.overrideWithValue(api),
  sessionDraftStoreProvider.overrideWithValue(store),
  scheduleApiProvider.overrideWithValue(_Schedule()),
  logApiProvider.overrideWithValue(_Log()),
];

Future<void> _openDetail(
  WidgetTester tester,
  FakeSessionApi api,
  MemoryDraftStore store,
) async {
  _tall(tester);
  await tester.pumpWidget(
    ProviderScope(
      overrides: _overrides(api, store),
      child: const MaterialApp(home: ScheduleDetailPage(id: 's1')),
    ),
  );
  await _p(tester);
}

void main() {
  testWidgets('Hiện đồng hồ và hiệp tập ở chiều rộng 360 với giao diện VieGym', (tester) async {
    tester.view.physicalSize = const Size(1080, 2400);
    tester.view.devicePixelRatio = 3;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      ProviderScope(
        overrides: _overrides(FakeSessionApi(), MemoryDraftStore()),
        child: MaterialApp(
          theme: AppTheme.light(),
          home: const ScheduleDetailPage(id: 's1'),
        ),
      ),
    );
    await _p(tester);
    final start = find.byKey(const Key('schedule-start-log'));
    await tester.ensureVisible(start);
    await tester.tap(start);
    await _p(tester);
    expect(find.byKey(const Key('session-clock')).hitTestable(), findsOneWidget);
    expect(find.byKey(const Key('exercises[0].sets[0].done')).hitTestable(), findsOneWidget);
  });

  testWidgets('Bắt đầu → nhập hiệp → nghỉ → tạm dừng/tiếp tục → kết thúc → tổng kết', (
    tester,
  ) async {
    final api = FakeSessionApi();
    final store = MemoryDraftStore();
    await _openDetail(tester, api, store);

    await tester.tap(find.byKey(const Key('schedule-start-log')));
    await _p(tester);
    expect(api.calls, contains('start:s1'));
    expect(api.keys.single, isNotEmpty);
    expect(find.byKey(const Key('session-clock')), findsOneWidget);
    // serverNow − startedAt = 10 phút.
    expect(
      tester.widget<Text>(find.byKey(const Key('session-clock'))).data,
      startsWith('10:0'),
    );
    expect(find.text('1. Đẩy ngực'), findsOneWidget);
    expect(store.data['u1']?.sessionId, 'ss1');

    // Hiệp 1: sửa số lần/tạ rồi tick → bật đồng hồ nghỉ 90 giây.
    await tester.enterText(find.byKey(const Key('exercises[0].sets[0].reps')), '9');
    await tester.enterText(find.byKey(const Key('exercises[0].sets[0].weightKg')), '42,5');
    await tester.tap(find.byKey(const Key('exercises[0].sets[0].done')));
    await tester.pump();
    expect(find.byKey(const Key('session-rest')), findsOneWidget);
    expect(find.text('Nghỉ 01:30'), findsOneWidget);
    expect(store.data['u1']!.exercises.first.sets.first.reps, '9');

    await tester.tap(find.byKey(const Key('session-rest-skip')));
    await tester.pump();
    expect(find.byKey(const Key('session-rest')), findsNothing);

    // Tạm dừng: đồng hồ đứng theo pausedAt (server), rồi tiếp tục.
    await tester.tap(find.byKey(const Key('session-pause-resume')));
    await _p(tester);
    expect(api.calls, contains('pause'));
    expect(find.text('Tiếp tục'), findsOneWidget);
    expect(tester.widget<Text>(find.byKey(const Key('session-clock'))).data, '10:00');
    await tester.tap(find.byKey(const Key('session-pause-resume')));
    await _p(tester);
    expect(api.calls, contains('resume'));
    // 11:00 trôi qua − 60 giây tạm dừng.
    expect(
      tester.widget<Text>(find.byKey(const Key('session-clock'))).data,
      startsWith('10:0'),
    );

    // Kết thúc.
    await tester.ensureVisible(find.byKey(const Key('session-finish')));
    await tester.tap(find.byKey(const Key('session-finish')));
    await _p(tester);
    final body = api.finishBody!;
    final sets = (body['exercises'] as List).single['sets'] as List;
    expect(sets[0], containsPair('reps', 9));
    expect(sets[0], containsPair('weightKg', 42.5));
    expect(sets[0], containsPair('completed', true));
    expect(sets[1], containsPair('completed', false));
    expect(api.keys.length, 2); // start + finish đều có Idempotency-Key
    expect(store.data, isEmpty);

    // Tổng kết: volume, thời lượng, kcal, huy hiệu PR (có previousValue).
    expect(find.text('Khối lượng: 5.400 kg'), findsOneWidget);
    expect(find.text('Thời lượng: 52 phút'), findsOneWidget);
    expect(find.textContaining('Kcal ước tính: ~312'), findsOneWidget);
    expect(find.byKey(const Key('log-pr-card')), findsOneWidget);
  });

  testWidgets('Chưa hoàn thành hiệp nào: không gửi finish', (tester) async {
    final api = FakeSessionApi();
    await _openDetail(tester, api, MemoryDraftStore());
    await tester.tap(find.byKey(const Key('schedule-start-log')));
    await _p(tester);
    await tester.ensureVisible(find.byKey(const Key('session-finish')));
    await tester.tap(find.byKey(const Key('session-finish')));
    await _p(tester);
    expect(api.calls, isNot(contains('finish')));
    expect(find.textContaining('ít nhất một hiệp'), findsOneWidget);
  });

  testWidgets('ACTIVE_SESSION_EXISTS: đề nghị tiếp tục buổi đang tập', (tester) async {
    final api = FakeSessionApi(
      activeSession: WorkoutSession.fromJson(sessionJson(id: 'other')),
    )..startError = apiError(409, 'ACTIVE_SESSION_EXISTS', details: {'activeSessionId': 'other'});
    await _openDetail(tester, api, MemoryDraftStore());
    await tester.tap(find.byKey(const Key('schedule-start-log')));
    await _p(tester);
    expect(find.text('Bạn đang có buổi tập khác'), findsOneWidget);
    await tester.tap(find.byKey(const Key('session-resume-existing')));
    await _p(tester);
    expect(api.calls, contains('active'));
    expect(find.byKey(const Key('session-clock')), findsOneWidget);
  });

  testWidgets('Mất mạng khi kết thúc: giữ nháp, gửi lại cùng Idempotency-Key', (
    tester,
  ) async {
    final api = FakeSessionApi()..finishError = const NetworkException();
    final store = MemoryDraftStore();
    await _openDetail(tester, api, store);
    await tester.tap(find.byKey(const Key('schedule-start-log')));
    await _p(tester);
    await tester.tap(find.byKey(const Key('exercises[0].sets[0].done')));
    await tester.pump();
    await tester.ensureVisible(find.byKey(const Key('session-finish')));
    await tester.tap(find.byKey(const Key('session-finish')));
    await _p(tester);
    expect(find.textContaining('lưu trên máy'), findsOneWidget);
    expect(store.data['u1']!.finishKey, isNotNull);
    await tester.tap(find.byKey(const Key('session-finish')));
    await _p(tester);
    expect(api.keys[1], api.keys[2]);
    expect(find.byKey(const Key('log-pr-card')), findsOneWidget);
  });

  test('Khôi phục nháp sau khi app bị tắt (server vẫn báo đang tập)', () async {
    final store = MemoryDraftStore();
    final session = WorkoutSession.fromJson(sessionJson());
    final saved = SessionDraft.fromSession(session);
    saved.exercises.first.sets.first
      ..reps = '12'
      ..weight = '50'
      ..done = true;
    await store.save('u1', saved);

    final api = FakeSessionApi(activeSession: session);
    final container = ProviderContainer(overrides: _overrides(api, store));
    addTearDown(container.dispose);
    await container.read(authControllerProvider.future);
    final found = await container.read(liveSessionProvider.notifier).restore();
    expect(found, isTrue);
    final s = container.read(liveSessionProvider)!.draft.exercises.first.sets.first;
    expect((s.reps, s.weight, s.done), ('12', '50', true));
  });

  test('Server không còn buổi đang tập: xóa nháp cũ', () async {
    final store = MemoryDraftStore();
    await store.save('u1', SessionDraft.fromSession(WorkoutSession.fromJson(sessionJson())));
    final container = ProviderContainer(
      overrides: _overrides(FakeSessionApi(), store),
    );
    addTearDown(container.dispose);
    await container.read(authControllerProvider.future);
    final c = container.read(liveSessionProvider.notifier);
    expect(await c.restore(), isFalse);
    expect(store.data, isEmpty);
    expect(c.droppedExpiredDraft, isTrue);

    // Lần sau không còn nháp: không báo nữa.
    expect(await c.restore(), isFalse);
    expect(c.droppedExpiredDraft, isFalse);
  });

  test('Sửa số liệu hoặc tick hiệp: khóa Idempotency-Key kết thúc bị bỏ để gửi lại đúng nội dung', () async {
    final store = MemoryDraftStore();
    final session = WorkoutSession.fromJson(sessionJson());
    final container = ProviderContainer(
      overrides: _overrides(FakeSessionApi(activeSession: session), store),
    );
    addTearDown(container.dispose);
    await container.read(authControllerProvider.future);
    final c = container.read(liveSessionProvider.notifier);
    await c.adopt(session);
    final draft = container.read(liveSessionProvider)!.draft;
    draft.finishKey = 'k1';
    c.edit((d) => d.note = 'x');
    expect(draft.finishKey, isNull);
    draft.finishKey = 'k2';
    c.toggleSet(session.exercises.first.exerciseId, 0);
    expect(draft.finishKey, isNull);
  });

  testWidgets('Bỏ buổi gọi discard và xóa nháp', (tester) async {
    final api = FakeSessionApi();
    final store = MemoryDraftStore();
    await _openDetail(tester, api, store);
    await tester.tap(find.byKey(const Key('schedule-start-log')));
    await _p(tester);
    await tester.tap(find.byKey(const Key('session-menu')));
    await _p(tester);
    await tester.tap(find.byKey(const Key('session-discard')));
    await _p(tester);
    await tester.tap(find.byKey(const Key('session-discard-confirm')));
    await _p(tester);
    expect(api.calls, contains('discard'));
    expect(store.data, isEmpty);
    expect(find.byType(LiveSessionPage), findsNothing);
  });

  group('Xếp lịch theo thứ', () {
    test('T2/T4/T6 trong 2 tuần, xoay vòng 3 buổi', () {
      final slots = planSlots(
        start: DateTime.utc(2026, 12, 14), // Thứ Hai
        weekdays: {DateTime.monday, DateTime.wednesday, DateTime.friday},
        weeks: 2,
        dayCount: 3,
      );
      expect(slots.length, 6);
      expect(isoDate(slots.first.date), '2026-12-14');
      expect(isoDate(slots[5].date), '2026-12-25');
      expect(slots.map((s) => s.dayIndex), [0, 1, 2, 0, 1, 2]);
    });

    test('Cửa sổ trượt theo ngày bắt đầu (giống backend), không căn theo tuần', () {
      final slots = planSlots(
        start: DateTime.utc(2026, 12, 16), // Thứ Tư
        weekdays: {DateTime.monday, DateTime.wednesday},
        weeks: 1,
        dayCount: 2,
      );
      expect(slots.map((s) => isoDate(s.date)), ['2026-12-16', '2026-12-21']);
      expect(slots.map((s) => s.dayIndex), [0, 1]);
    });
  });
}

/// Màn buổi tập có đồng hồ tự tick mỗi giây nên không bao giờ "settle".
Future<void> _p(WidgetTester tester) async {
  for (var i = 0; i < 10; i++) {
    await tester.pump(const Duration(milliseconds: 100));
  }
}
