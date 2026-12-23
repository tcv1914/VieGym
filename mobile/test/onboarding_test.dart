import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/app/app.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/exercise/application/equipment_preferences.dart';
import 'package:mobile/features/exercise/data/catalog_models.dart';
import 'package:mobile/features/exercise/presentation/equipment_selection_page.dart';
import 'package:mobile/features/health/data/health_models.dart';
import 'package:mobile/features/onboarding/data/onboarding_draft.dart';
import 'package:mobile/features/onboarding/presentation/onboarding_flow.dart';

import 'phase4_fakes.dart';

OnboardingDraft _fullDraft({
  int step = 0,
  CalculationSex sex = CalculationSex.male,
  FitnessGoal goal = FitnessGoal.gainMuscle,
  double? target = 65.0,
}) => OnboardingDraft(
  step: step,
  displayName: 'Minh',
  goal: goal,
  gender: Gender.male,
  calculationSex: sex,
  dateOfBirth: DateTime(1998, 5, 20),
  heightCm: 172.5,
  weightKg: 70.2,
  targetWeightKg: target,
  activityLevel: ActivityLevel.moderate,
  experience: TrainingExperience.intermediate,
);

Future<void> _pump(
  WidgetTester tester,
  List<Object> overrides, {
  VoidCallback? onFinished,
}) async {
  tester.view.physicalSize = const Size(1080, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final container = ProviderContainer(overrides: overrides.cast());
  addTearDown(container.dispose);
  await container.read(authControllerProvider.future);
  await tester.pumpWidget(
    UncontrolledProviderScope(
      container: container,
      child: MaterialApp(
        home: OnboardingFlow(onFinished: onFinished ?? () {}),
      ),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _next(WidgetTester tester) async {
  await tester.tap(find.byKey(const Key('onb-next')));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('Happy path: 12 bước gửi đúng body POST rồi sang chọn thiết bị', (
    tester,
  ) async {
    final health = FakeHealthApi();
    final drafts = MemoryDraftStore(_fullDraft());
    await _pump(tester, [
      ...phase4Overrides(
        auth: FakeAuth(healthDone: false, equipmentDone: false),
        health: health,
        drafts: drafts,
      ),
      equipmentPreferencesProvider.overrideWith(
        (ref) async => const EquipmentPreferences(
          selectedEquipmentIds: {},
          onboardingCompleted: false,
          equipment: [],
        ),
      ),
    ]);

    expect(find.text('Bước 1/12'), findsOneWidget);
    for (var i = 0; i < 11; i++) {
      await _next(tester);
    }
    expect(find.text('Bước 12/12'), findsOneWidget);
    expect(find.byKey(const Key('onb-summary')), findsOneWidget);
    await _next(tester); // Hoàn tất

    expect(health.names, ['Minh']);
    expect(health.posts, [
      {
        'dateOfBirth': '1998-05-20',
        'gender': 'MALE',
        'calculationSex': 'MALE',
        'heightCm': 172.5,
        'activityLevel': 'MODERATE',
        'fitnessGoal': 'GAIN_MUSCLE',
        'trainingExperience': 'INTERMEDIATE',
        'targetWeightKg': 65.0,
        'currentWeightKg': 70.2,
      },
    ]);
    expect(drafts.cleared, isTrue);
    expect(health.avoidSaves, isEmpty);
    expect(find.byKey(const Key('health-target-kcal')), findsOneWidget);
    expect(find.text('2.850 kcal'), findsOneWidget);

    await tester.tap(find.byKey(const Key('onb-finish')));
    await tester.pumpAndSettle();
    expect(find.byType(EquipmentSelectionPage), findsOneWidget);
  });

  testWidgets('INCOMPLETE: giải thích lý do, không có mục tiêu giả', (
    tester,
  ) async {
    final health = FakeHealthApi(
      result: {
        'calculationStatus': 'INCOMPLETE',
        'incompleteReason': 'CALCULATION_SEX_REQUIRED',
        'metrics': {'bmi': 23.59, 'bmrKcal': null, 'tdeeKcal': null},
        'nutritionTarget': null,
      },
    );
    await _pump(tester, [
      ...phase4Overrides(
        auth: FakeAuth(healthDone: false),
        health: health,
        drafts: MemoryDraftStore(
          _fullDraft(step: 11, sex: CalculationSex.unspecified),
        ),
      ),
    ]);
    await _next(tester);
    expect(find.byKey(const Key('health-target')), findsNothing);
    expect(find.byKey(const Key('health-incomplete-text')), findsOneWidget);
    expect(find.textContaining('giới tính dùng để tính'), findsOneWidget);
    expect(health.posts.single['calculationSex'], 'UNSPECIFIED');
  });

  test('Mỗi lý do INCOMPLETE có lời giải thích riêng', () {
    final texts = {
      for (final r in [
        'CALCULATION_SEX_REQUIRED',
        'UNSUPPORTED_AGE',
        'CALORIES_BELOW_SAFETY_THRESHOLD',
        'INVALID_MACRO_RESULT',
      ])
        incompleteReasonText(r),
    };
    expect(texts, hasLength(4));
    expect(texts, isNot(contains(incompleteReasonText(null))));
  });

  testWidgets('Tiến độ, quay lại và khôi phục nháp', (tester) async {
    final drafts = MemoryDraftStore(_fullDraft(step: 4));
    await _pump(tester, [
      ...phase4Overrides(auth: FakeAuth(healthDone: false), drafts: drafts),
    ]);
    expect(find.text('Bước 5/12'), findsOneWidget);
    await tester.tap(find.byKey(const Key('onb-back')));
    await tester.pumpAndSettle();
    expect(find.text('Bước 4/12'), findsOneWidget);
    expect(find.textContaining('không tự suy ra'), findsOneWidget);
    expect(drafts.draft!.step, 3);
  });

  testWidgets('Bước 4 cho chọn "Không muốn cung cấp"', (tester) async {
    final drafts = MemoryDraftStore(_fullDraft(step: 3));
    await _pump(tester, [
      ...phase4Overrides(auth: FakeAuth(healthDone: false), drafts: drafts),
    ]);
    await tester.tap(find.byKey(const Key('opt-UNSPECIFIED')));
    await tester.pumpAndSettle();
    expect(drafts.draft!.calculationSex, CalculationSex.unspecified);
  });

  testWidgets('AuthGate chặn bằng onboarding khi chưa có hồ sơ', (tester) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: phase4Overrides(
          auth: FakeAuth(healthDone: false),
          drafts: MemoryDraftStore(),
        ),
        child: const VieGymApp(),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.byType(OnboardingFlow), findsOneWidget);
  });

  testWidgets('Giảm cân mà mục tiêu không nhỏ hơn hiện tại: cảnh báo, chặn Tiếp tục', (
    tester,
  ) async {
    final drafts = MemoryDraftStore(
      _fullDraft(step: 7, goal: FitnessGoal.loseWeight, target: 75),
    );
    await _pump(tester, [
      ...phase4Overrides(auth: FakeAuth(healthDone: false), drafts: drafts),
    ]);
    expect(find.byKey(const Key('onb-target-error')), findsOneWidget);
    await _next(tester);
    expect(find.text('Bước 8/12'), findsOneWidget);
    expect(drafts.draft!.step, 7);

    // Bỏ qua cân nặng mục tiêu vẫn đi tiếp được.
    await tester.tap(find.byKey(const Key('onb-skip')));
    await tester.pumpAndSettle();
    expect(find.text('Bước 9/12'), findsOneWidget);
  });

  testWidgets('Tăng cân mà quay lại đổi mục tiêu: bước xác nhận chặn Hoàn tất', (
    tester,
  ) async {
    final health = FakeHealthApi();
    await _pump(tester, [
      ...phase4Overrides(
        auth: FakeAuth(healthDone: false),
        health: health,
        drafts: MemoryDraftStore(
          _fullDraft(step: 11, goal: FitnessGoal.gainWeight, target: 60),
        ),
      ),
    ]);
    expect(find.byKey(const Key('onb-target-error')), findsOneWidget);
    await _next(tester);
    expect(health.posts, isEmpty);
  });

  testWidgets('Chọn món không ăn được rồi lưu sau khi tạo hồ sơ', (tester) async {
    final health = FakeHealthApi();
    final drafts = MemoryDraftStore(_fullDraft(step: 10));
    await _pump(tester, [
      ...phase4Overrides(
        auth: FakeAuth(healthDone: false),
        health: health,
        drafts: drafts,
      ),
    ]);
    expect(find.byKey(const Key('onb-skip-avoid')), findsOneWidget);
    await tester.tap(find.byKey(const Key('avoid-Hải sản')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('avoid-input')), 'sầu riêng, mắm tôm');
    await tester.tap(find.byKey(const Key('avoid-add')));
    await tester.pumpAndSettle();
    expect(drafts.draft!.avoidFoods, ['Hải sản', 'sầu riêng', 'mắm tôm']);

    await _next(tester);
    expect(find.text('Hải sản, sầu riêng, mắm tôm'), findsOneWidget);
    await _next(tester); // Hoàn tất
    expect(health.posts, hasLength(1));
    expect(health.avoidSaves, [
      ['Hải sản', 'sầu riêng', 'mắm tôm'],
    ]);
  });
}
