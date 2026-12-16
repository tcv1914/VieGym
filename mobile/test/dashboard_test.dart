import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/dashboard/data/dashboard_models.dart';
import 'package:mobile/features/dashboard/presentation/dashboard_page.dart';

import 'insight_fakes.dart';
import 'phase4_fakes.dart';

Map<String, dynamic> _full({double? rate = 0.67}) => {
  'date': '2026-12-15',
  'nutrition': {
    'target': {
      'caloriesKcal': 2850,
      'proteinG': 140,
      'carbsG': 394,
      'fatG': 79,
    },
    'consumed': {
      'caloriesKcal': 1200,
      'proteinG': 70,
      'carbsG': 150,
      'fatG': 30,
    },
    'remaining': {
      'caloriesKcal': 1650,
      'proteinG': 70,
      'carbsG': 244,
      'fatG': 49,
    },
    'hasMealPlan': true,
  },
  'workout': {
    'today': [
      {'title': 'Ngày tập ngực', 'startTime': '18:00', 'status': 'SCHEDULED'},
    ],
    'next': {'title': 'Ngày tập chân', 'scheduledDate': '2026-12-17'},
    'completion': {
      'windowFrom': '2026-12-13',
      'windowTo': '2026-12-15',
      'scheduledEligible': 3,
      'completedEligible': 2,
      'rate': rate,
    },
  },
  'body': {'currentWeightKg': 70.2, 'bmi': 23.59, 'trend': 'DOWN'},
  'recommendations': [],
  'missingData': [],
  'generatedAt': '2026-12-15T08:30:00Z',
};

Future<void> _pump(
  WidgetTester tester,
  Map<String, dynamic> json, {
  FakeInsightApi? insight,
}) async {
  tester.view.physicalSize = const Size(1080, 3200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final container = ProviderContainer(
    overrides: phase4Overrides(
      dashboard: FakeDashboardApi(json),
      insight: insight,
    ),
  );
  addTearDown(container.dispose);
  await container.read(authControllerProvider.future);
  await tester.pumpWidget(
    UncontrolledProviderScope(
      container: container,
      child: const MaterialApp(home: DashboardPage()),
    ),
  );
  await tester.pumpAndSettle();
}

String _text(WidgetTester tester, String key) =>
    tester.widget<Text>(find.byKey(Key(key))).data!;

void main() {
  testWidgets('Hiển thị lời chào và số liệu do backend trả', (tester) async {
    await _pump(tester, _full());
    expect(find.text('Xin chào, Minh'), findsOneWidget);
    expect(_text(tester, 'nutrition-target'), '2.850 kcal');
    expect(_text(tester, 'nutrition-consumed'), '1.200 kcal');
    expect(_text(tester, 'nutrition-remaining'), '1.650 kcal');
    expect(_text(tester, 'macro-protein-text'), '70 / 140 g');
    final bar = tester.widget<LinearProgressIndicator>(
      find.byKey(const Key('macro-protein')),
    );
    expect(bar.value, closeTo(0.5, 1e-9));
    expect(find.text('Ngày tập ngực · 18:00'), findsOneWidget);
    expect(find.textContaining('Ngày tập chân'), findsOneWidget);
    expect(_text(tester, 'completion-rate'), '67%');
    expect(_text(tester, 'body-weight'), '70,2 kg');
    expect(_text(tester, 'body-bmi'), '23,59');
    expect(find.byKey(const Key('body-trend')), findsOneWidget);
    expect(find.byKey(const Key('dashboard-empty-health')), findsNothing);
  });

  testWidgets('thẻ đánh giá sức khỏe AI nằm trên Trang chủ', (tester) async {
    final insight = FakeInsightApi()
      ..health = {
        ...emptyInsightJson('HEALTH'),
        'evaluation': {
          'summary': 'Bạn tập đều đặn tuần này.',
          'points': ['Nghỉ đủ giấc'],
          'generatedAt': '2026-12-06T08:00:00Z',
        },
      };
    await _pump(tester, _full(), insight: insight);
    await tester.scrollUntilVisible(
      find.byKey(const Key('health-coach-card')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Đánh giá sức khỏe AI'), findsOneWidget);
    expect(find.textContaining('Nghỉ đủ giấc'), findsOneWidget);
  });

  testWidgets('rate null hiển thị "—", không phải 0%', (tester) async {
    await _pump(tester, _full(rate: null));
    expect(_text(tester, 'completion-rate'), '—');
  });

  testWidgets('missingData HEALTH_PROFILE: trạng thái trống kèm hành động', (
    tester,
  ) async {
    await _pump(tester, {
      'date': '2026-12-15',
      'nutrition': {
        'target': null,
        'consumed': null,
        'remaining': null,
        'hasMealPlan': false,
      },
      'workout': {'today': [], 'next': null, 'completion': {'rate': null}},
      'body': {'currentWeightKg': null, 'bmi': null, 'trend': null},
      'recommendations': [],
      'missingData': ['HEALTH_PROFILE', 'MEAL_PLAN', 'WORKOUT_SCHEDULE'],
    });
    expect(find.byKey(const Key('dashboard-empty-health')), findsOneWidget);
    expect(find.text('Hoàn thành hồ sơ'), findsNWidgets(2));
    expect(find.byKey(const Key('dashboard-empty-workout')), findsOneWidget);
    expect(find.byKey(const Key('nutrition-target')), findsNothing);
    expect(find.byKey(const Key('body-weight')), findsNothing);
  });

  test('Model: missingData và macro rỗng', () {
    final d = Dashboard.fromJson({
      'date': '2026-12-15',
      'nutrition': {'target': {}, 'consumed': {}, 'remaining': {}},
      'missingData': ['MEAL_PLAN'],
    });
    expect(d.nutrition.target, isNull);
    expect(d.missing(MissingData.mealPlan), isTrue);
    expect(d.workout.completion.rate, isNull);
  });
}
