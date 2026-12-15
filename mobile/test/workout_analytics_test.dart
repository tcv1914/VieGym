import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/workout/analytics/data/analytics_api.dart';
import 'package:mobile/features/workout/analytics/data/analytics_models.dart';
import 'package:mobile/features/workout/analytics/presentation/analytics_page.dart';
import 'package:mobile/features/workout/progress/data/progress_api.dart';
import 'package:mobile/features/workout/progress/data/progress_models.dart';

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

Map<String, dynamic> _json(
  String range, {
  double volume = 12000,
  Object? overload = 12.5,
}) => {
  'range': range,
  'from': '2026-12-14',
  'to': '2026-12-20',
  'totals': {
    'volumeKg': volume,
    'workouts': 3,
    'durationMinutes': 150,
    'completedSets': 40,
  },
  'previous': {'volumeKg': 10666.0},
  'progressiveOverloadPct': overload,
  'split': {
    'PUSH': {'volumeKg': 6000, 'pct': 50.0},
    'PULL': {'volumeKg': 3600, 'pct': 30.0},
    'LEGS': {'volumeKg': 2400, 'pct': 20.0},
    'OTHER': {'volumeKg': 0, 'pct': 0},
  },
  'volumeSeries': [
    {'date': '2026-12-14', 'volumeKg': 4000},
    {'date': '2026-12-16', 'volumeKg': 8000},
  ],
  'completion': {'completed': 3, 'eligible': 4, 'rate': 0.75},
};

class _FakeAnalyticsApi implements AnalyticsApi {
  final calls = <AnalyticsRange>[];
  Object? analyticsError;
  Object? Function(AnalyticsRange)? overloadFor;
  List<MuscleRecovery> recoveryList = const [];

  @override
  Future<Analytics> analytics(AnalyticsRange range) async {
    calls.add(range);
    final e = analyticsError;
    if (e != null) throw e;
    return Analytics.fromJson(
      _json(
        range.code,
        volume: range == AnalyticsRange.week ? 12000 : 50000,
        overload: overloadFor == null ? 12.5 : overloadFor!(range),
      ),
    );
  }

  @override
  Future<List<MuscleRecovery>> recovery() async => recoveryList;
}

class _FakeProgressApi implements ProgressApi {
  _FakeProgressApi(this.list);
  final List<WorkoutRecord> list;
  @override
  Future<List<WorkoutRecord>> records() async => list;
  @override
  Future<ExerciseProgress> progress(
    String exerciseId, {
    required DateTime from,
    required DateTime to,
  }) => throw UnimplementedError();
}

MuscleRecovery _muscle(String id, String name, RecoveryStatus s) =>
    MuscleRecovery(
      muscleGroupId: id,
      name: name,
      lastTrainedAt: s == RecoveryStatus.ready ? null : DateTime(2026, 12, 14),
      hoursSince: 20,
      recoveryHours: 72,
      recoveryPct: s == RecoveryStatus.recovering ? 30 : 80,
      status: s,
    );

Widget _app(
  _FakeAnalyticsApi api, {
  List<WorkoutRecord> records = const [],
}) => ProviderScope(
  overrides: [
    authControllerProvider.overrideWith(_SignedIn.new),
    analyticsApiProvider.overrideWithValue(api),
    progressApiProvider.overrideWithValue(_FakeProgressApi(records)),
  ],
  child: const MaterialApp(home: AnalyticsPage()),
);

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(1200, 6000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

void main() {
  test('parse: weekStart thay cho date; overload null; completion %', () {
    final j = _json('QUARTER', overload: null);
    j['volumeSeries'] = [
      {'weekStart': '2026-12-07', 'volumeKg': 100},
    ];
    final a = Analytics.fromJson(j);
    expect(a.progressiveOverloadPct, isNull);
    expect(a.volumeSeries.single.date, DateTime.utc(2026, 12, 7));
    expect(a.completion.percent, 75);
    expect(a.split[SplitGroup.push]!.pct, 50);
    expect(overloadText(null), '—');
    expect(overloadText(12.5), '+12,5%');
    expect(overloadText(-3), '-3,0%');
  });

  testWidgets('Hiển thị tổng tải, overload, phân bổ, completion; đổi kỳ gọi lại API', (
    tester,
  ) async {
    _tall(tester);
    final api = _FakeAnalyticsApi();
    await tester.pumpWidget(_app(api));
    await tester.pumpAndSettle();
    expect(api.calls, [AnalyticsRange.week]);
    expect(find.text('12.000 kg'), findsOneWidget);
    expect(find.text('+12,5%'), findsOneWidget);
    expect(find.byKey(const Key('split-PUSH')), findsOneWidget);
    expect(find.byKey(const Key('split-LEGS')), findsOneWidget);
    expect(find.byKey(const Key('series-2026-12-16')), findsOneWidget);
    expect(find.text('75%  (3/4 buổi)'), findsOneWidget);

    await tester.tap(find.byKey(const Key('range-MONTH')));
    await tester.pumpAndSettle();
    expect(api.calls, [AnalyticsRange.week, AnalyticsRange.month]);
    expect(find.text('50.000 kg'), findsOneWidget);

    await tester.tap(find.byKey(const Key('range-QUARTER')));
    await tester.pumpAndSettle();
    expect(api.calls.last, AnalyticsRange.quarter);
  });

  testWidgets('progressiveOverloadPct null hiển thị "—"', (tester) async {
    _tall(tester);
    final api = _FakeAnalyticsApi()..overloadFor = (_) => null;
    await tester.pumpWidget(_app(api));
    await tester.pumpAndSettle();
    final text = tester.widget<Text>(find.byKey(const Key('analytics-overload')));
    expect(text.data, '—');
  });

  testWidgets('Ma trận phục hồi hiện đủ trạng thái', (tester) async {
    _tall(tester);
    final api = _FakeAnalyticsApi()
      ..recoveryList = [
        _muscle('m1', 'Ngực', RecoveryStatus.recovering),
        _muscle('m2', 'Lưng', RecoveryStatus.partial),
        _muscle('m3', 'Vai', RecoveryStatus.ready),
      ];
    await tester.pumpWidget(_app(api));
    await tester.pumpAndSettle();
    expect(find.text('Ngực'), findsOneWidget);
    expect(find.text('Đang hồi phục'), findsWidgets);
    expect(
      tester.widget<Text>(find.byKey(const Key('recovery-status-m1'))).data,
      'Đang hồi phục',
    );
    expect(
      tester.widget<Text>(find.byKey(const Key('recovery-status-m2'))).data,
      'Gần hồi phục',
    );
    expect(
      tester.widget<Text>(find.byKey(const Key('recovery-status-m3'))).data,
      'Sẵn sàng',
    );
    Color colorOf(String id) =>
        (tester.widget<Container>(find.byKey(Key('recovery-$id'))).decoration!
                as BoxDecoration)
            .color!;
    expect(colorOf('m3'), recoveryAccent);
    expect(colorOf('m1'), isNot(colorOf('m3')));
    expect(colorOf('m2'), isNot(colorOf('m1')));
  });

  testWidgets('Danh sách PR và trạng thái rỗng', (tester) async {
    _tall(tester);
    await tester.pumpWidget(
      _app(
        _FakeAnalyticsApi(),
        records: [
          WorkoutRecord(
            exerciseId: 'e1',
            exerciseName: 'Bench Press',
            type: PrType.maxWeight,
            value: 62.5,
            previousValue: 60,
            achievedOn: DateTime.utc(2026, 12, 10),
          ),
        ],
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Bench Press'), findsOneWidget);
    expect(find.text('62,5 kg'), findsOneWidget);
    expect(find.textContaining('trước 60 kg'), findsOneWidget);

  });

  testWidgets('Chưa có PR: hiện trạng thái rỗng', (tester) async {
    _tall(tester);
    await tester.pumpWidget(_app(_FakeAnalyticsApi()));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('analytics-records-empty')), findsOneWidget);
  });

  testWidgets('Lỗi analytics: hiện lỗi + Thử lại gọi lại', (tester) async {
    _tall(tester);
    final api = _FakeAnalyticsApi()
      ..analyticsError = Exception('Mạng lỗi');
    await tester.pumpWidget(_app(api));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('analytics-error')), findsOneWidget);
    api.analyticsError = null;
    await tester.tap(find.text('Thử lại'));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('analytics-error')), findsNothing);
    expect(find.text('12.000 kg'), findsOneWidget);
    expect(api.calls.length, 2);
  });
}
