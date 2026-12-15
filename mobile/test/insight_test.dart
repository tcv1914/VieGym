import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/ai/insight/data/insight_api.dart';
import 'package:mobile/features/ai/insight/data/insight_models.dart';
import 'package:mobile/features/ai/insight/presentation/health_coach_card.dart';
import 'package:mobile/features/ai/insight/presentation/nutrition_coach_card.dart';
import 'package:mobile/features/ai/insight/presentation/training_coach_card.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/nutrition/meal/application/meal_plan_controller.dart';
import 'package:mobile/features/nutrition/meal/data/meal_api.dart';
import 'package:mobile/features/nutrition/meal/data/meal_models.dart';
import 'package:mobile/features/workout/program/data/program_api.dart';
import 'package:mobile/features/workout/program/data/program_models.dart';

import 'insight_fakes.dart';

class _SignedIn extends AuthController {
  @override
  Future<AuthState> build() async => const Authenticated(
    AuthUser(
      id: 'u1',
      email: 'a@example.com',
      fullName: 'A',
      role: 'USER',
      hasHealthProfile: true,
    ),
  );
}

Map<String, dynamic> _n(num k) => {
  'kcal': k,
  'proteinG': 0,
  'carbsG': 0,
  'fatG': 0,
};

MealPlan _plan(DateTime date, {int entries = 0}) => MealPlan.fromJson({
  'date': isoDate(date),
  'entryCount': entries,
  'meals': {
    for (final t in MealType.values)
      t.code: entries == 0 || t != MealType.lunch
          ? []
          : [
              {
                'id': 'e1',
                'foodId': 'f',
                'foodName': 'Cơm',
                'mealType': 'LUNCH',
                'servingDescription': '1 chén',
                'servings': 1,
                'kcalPerServing': 200,
                'proteinPerServingG': 1,
                'carbsPerServingG': 1,
                'fatPerServingG': 1,
                'kcal': 200,
                'proteinG': 1,
                'carbsG': 1,
                'fatG': 1,
                'dataQuality': 'SOURCED',
              },
            ],
  },
  'mealTotals': {for (final t in MealType.values) t.code: _n(0)},
  'totals': _n(entries * 200),
  'targets': null,
  'remaining': null,
  'targetsCalculatedAt': null,
});

class _FakeMealApi implements MealApi {
  @override
  Future<MealPlan> get(DateTime date) async => _plan(date);

  @override
  noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeProgramApi implements ProgramApi {
  final created = <Map<String, dynamic>>[];

  @override
  Future<ProgramDetail> create(Map<String, dynamic> body) async {
    created.add(body);
    return ProgramDetail(
      id: 'p-new',
      name: body['name'] as String,
      isTemplate: false,
      isActive: false,
      version: 0,
      days: const [],
    );
  }

  @override
  noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

List<Override> _overrides(FakeInsightApi api, {_FakeProgramApi? program}) => [
  authControllerProvider.overrideWith(_SignedIn.new),
  insightApiProvider.overrideWithValue(api),
  programApiProvider.overrideWithValue(program ?? _FakeProgramApi()),
  mealApiProvider.overrideWithValue(_FakeMealApi()),
];

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(900, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

Widget _training(FakeInsightApi api, {_FakeProgramApi? program}) =>
    ProviderScope(
      overrides: _overrides(api, program: program),
      child: const MaterialApp(
        home: Scaffold(body: SingleChildScrollView(child: TrainingCoachCard())),
      ),
    );

Map<String, dynamic> _insight({
  String domain = 'TRAINING',
  bool hasActivePlan = true,
  List<Map<String, String>> reminders = const [],
  Map<String, dynamic>? evaluation,
  String? error,
  int refreshesLeft = 2,
  bool canSuggest = false,
}) => {
  'domain': domain,
  'hasActivePlan': hasActivePlan,
  'reminders': reminders,
  'evaluation': evaluation,
  'evaluationError': error,
  'refreshesLeft': refreshesLeft,
  'suggestionsLeft': 3,
  'canSuggest': canSuggest,
};

final _evalJson = {
  'summary': 'Bạn tập đều đặn **tuần này**.',
  'points': ['Tăng khối lượng ngực', 'Nghỉ đủ giấc'],
  'generatedAt': '2026-12-06T08:00:00Z',
};

ApiException _api(String code, int status) =>
    ApiException('msg $code', statusCode: status, code: code);

void main() {
  group('Phân tích §11.2', () {
    test('insight đầy đủ và insight lỗi đánh giá', () {
      final i = Insight.fromJson(
        _insight(
          reminders: [
            {'type': 'TODAY_SESSION', 'message': 'Hôm nay: Ngực'},
          ],
          evaluation: _evalJson,
        ),
      );
      expect(i.domain, 'TRAINING');
      expect(i.hasActivePlan, isTrue);
      expect(i.reminders.single.type, 'TODAY_SESSION');
      expect(i.evaluation!.points, hasLength(2));
      expect(
        i.evaluation!.generatedAt.toUtc(),
        DateTime.utc(2026, 12, 6, 8),
      );
      expect(i.refreshesLeft, 2);
      expect(i.suggestionsLeft, 3);
      expect(i.canSuggest, isFalse);

      final e = Insight.fromJson(
        _insight(
          domain: 'NUTRITION',
          hasActivePlan: false,
          error: 'AI_RATE_LIMITED',
          canSuggest: true,
        ),
      );
      expect(e.evaluation, isNull);
      expect(e.evaluationError, 'AI_RATE_LIMITED');
      expect(e.canSuggest, isTrue);
    });

    test('gợi ý giáo án -> bản nháp form', () {
      final s = ProgramSuggestion.fromJson(programSuggestionJson);
      expect(s.id, 'ps1');
      expect(s.suggestionsLeft, 2);
      expect(s.days, hasLength(2));
      expect(s.days.first.exercises.first.muscleGroup, 'CHEST');
      expect(s.days.first.exercises.last.thumbnailUrl, '/media/ex2.jpg');
      final d = s.toDraft();
      expect(d.isNew, isTrue);
      expect(d.name, 'Toàn thân 3 buổi – tạ đơn');
      expect(d.days.map((x) => x.name), ['Buổi A – Thân trên', 'Buổi B – Chân']);
      expect(d.days.first.exercises.first.sets, '3');
      expect(d.days.first.exercises.first.rest, '90');
      expect(d.validate(), isEmpty);
      expect(d.toJson()['days'], isNotEmpty);
    });

    test('gợi ý thực đơn', () {
      final m = MealSuggestion.fromJson(mealSuggestionJson);
      expect(m.date, DateTime.utc(2026, 12, 6));
      expect(m.meals, hasLength(2));
      expect(m.meals.last.items.single.servings, 1.5);
      expect(m.meals.first.kcal, 450);
      expect(m.totals.kcal, 1050);
      expect(m.target!.protein, 130);
      expect(m.applied, isFalse);
      expect(m.suggestionsLeft, 2);
    });
  });

  group('TrainingCoachCard', () {
    testWidgets('đang tải: hiện skeleton', (tester) async {
      final api = FakeInsightApi();
      final hold = Completer<void>();
      api.onTraining = () => null;
      final slow = _SlowApi(api, hold.future);
      await tester.pumpWidget(
        ProviderScope(
          overrides: _overrides(slow),
          child: const MaterialApp(home: Scaffold(body: TrainingCoachCard())),
        ),
      );
      await tester.pump();
      expect(find.byKey(const Key('coach-skeleton')), findsOneWidget);
      hold.complete();
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('coach-skeleton')), findsNothing);
    });

    testWidgets('chỉ nhắc nhở: không hiện đánh giá/đánh giá lại', (tester) async {
      _tall(tester);
      final api = FakeInsightApi()
        ..training = _insight(
          reminders: [
            {'type': 'TODAY_SESSION', 'message': 'Hôm nay: Ngực – Tay sau'},
            {'type': 'STREAK', 'message': 'Chuỗi 4 ngày, giữ vững nhé'},
          ],
          evaluation: _evalJson,
        );
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      expect(find.text('Hôm nay: Ngực – Tay sau'), findsOneWidget);
      expect(find.text('Chuỗi 4 ngày, giữ vững nhé'), findsOneWidget);
      expect(find.byKey(const Key('coach-evaluation')), findsNothing);
      expect(find.byKey(const Key('coach-refresh')), findsNothing);
      expect(find.byKey(const Key('coach-suggest')), findsNothing);
    });

    testWidgets('evaluationError: bỏ qua, vẫn giữ nhắc nhở', (tester) async {
      final api = FakeInsightApi()
        ..training = _insight(
          reminders: [
            {'type': 'MISSED_SESSIONS', 'message': 'Tuần này bạn đã bỏ 2 buổi'},
          ],
          error: 'AI_RATE_LIMITED',
        );
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      expect(find.text('Tuần này bạn đã bỏ 2 buổi'), findsOneWidget);
      expect(find.byKey(const Key('coach-evaluation-error')), findsNothing);
      expect(find.byKey(const Key('coach-evaluation')), findsNothing);
    });

    testWidgets('AI_DISABLED: ẩn phần AI, vẫn hiện nhắc nhở', (tester) async {
      final api = FakeInsightApi()
        ..training = _insight(
          reminders: [
            {'type': 'STREAK', 'message': 'Chuỗi 5 ngày'},
          ],
          error: 'AI_DISABLED',
          canSuggest: true,
        );
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      expect(find.text('Chuỗi 5 ngày'), findsOneWidget);
      expect(find.byKey(const Key('coach-evaluation-error')), findsNothing);
      expect(find.byKey(const Key('coach-suggest')), findsNothing);
    });

    testWidgets('canSuggest: hiện nút gợi ý giáo án', (tester) async {
      final api = FakeInsightApi()
        ..training = _insight(hasActivePlan: false, canSuggest: true);
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      expect(find.text('AI gợi ý giáo án cho bạn'), findsOneWidget);
    });

    testWidgets('tab Giáo án: banner gợi ý chỉ hiện khi canSuggest', (
      tester,
    ) async {
      Widget banner(FakeInsightApi api) => ProviderScope(
        overrides: _overrides(api),
        child: const MaterialApp(home: Scaffold(body: ProgramSuggestBanner())),
      );
      final api = FakeInsightApi()
        ..training = _insight(hasActivePlan: false, canSuggest: true);
      await tester.pumpWidget(banner(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('program-ai-suggest')), findsOneWidget);

      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(banner(FakeInsightApi()));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('program-ai-suggest-card')), findsNothing);
    });

    testWidgets('409 PROFILE_REQUIRED: nhắc điền hồ sơ', (tester) async {
      final api = FakeInsightApi()
        ..onTraining = () => _api('PROFILE_REQUIRED', 409);
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('coach-profile-required')), findsOneWidget);
      expect(find.text('Điền hồ sơ sức khỏe'), findsOneWidget);
    });

    testWidgets('không có gì để hiện: thẻ ẩn', (tester) async {
      await tester.pumpWidget(_training(FakeInsightApi()));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('coach-card')), findsNothing);
    });

    testWidgets(
      'gợi ý giáo án -> xem trước -> "Chỉnh và lưu" mở form điền sẵn -> lưu bằng POST',
      (tester) async {
        _tall(tester);
        final program = _FakeProgramApi();
        final api = FakeInsightApi()
          ..training = _insight(hasActivePlan: false, canSuggest: true)
          ..programJson = programSuggestionJson;
        await tester.pumpWidget(_training(api, program: program));
        await tester.pumpAndSettle();

        await tester.tap(find.byKey(const Key('coach-suggest')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const Key('days-4')));
        await tester.tap(find.byKey(Key('equip-${ProgramEquipment.dumbbellHome}')));
        await tester.tap(find.byKey(const Key('min-60')));
        await tester.pump();
        await tester.tap(find.byKey(const Key('program-suggest-submit')));
        await tester.pumpAndSettle();

        expect(api.programRequests.single, containsPair('daysPerWeek', 4));
        expect(
          api.programRequests.single,
          containsPair('equipment', 'DUMBBELL_HOME'),
        );
        expect(api.programRequests.single, containsPair('sessionMinutes', 60));
        expect(find.text('Toàn thân 3 buổi – tạ đơn'), findsOneWidget);
        expect(find.text('Đẩy tạ đơn'), findsOneWidget);
        expect(find.text('Tạo lại (còn 2 lượt)'), findsOneWidget);

        await tester.tap(find.byKey(const Key('program-suggest-edit')));
        await tester.pumpAndSettle();
        // Form giáo án mở với dữ liệu điền sẵn.
        expect(find.text('Toàn thân 3 buổi – tạ đơn'), findsWidgets);
        expect(find.text('Đẩy tạ đơn'), findsOneWidget);
        expect(find.text('Chèo tạ đơn'), findsOneWidget);

        await tester.tap(find.text('Lưu').last);
        await tester.pumpAndSettle();
        expect(program.created, hasLength(1));
        final body = program.created.single;
        expect(body['name'], 'Toàn thân 3 buổi – tạ đơn');
        expect((body['days'] as List), hasLength(2));
        final ex = ((body['days'] as List).first['exercises'] as List).first;
        expect(
          ex,
          allOf([
            containsPair('exerciseId', 'ex1'),
            containsPair('targetSets', 3),
            containsPair('targetRepsMin', 10),
            containsPair('targetRepsMax', 10),
            containsPair('restSeconds', 90),
          ]),
          );
      },
    );

    testWidgets('gửi lại cùng clientRequestId khi lỗi mạng; "Tạo lại" đổi key', (
      tester,
    ) async {
      _tall(tester);
      var fail = true;
      final api = FakeInsightApi()
        ..training = _insight(hasActivePlan: false, canSuggest: true)
        ..programJson = programSuggestionJson
        ..onProgram = (_) {
          if (fail) {
            fail = false;
            return const NetworkException();
          }
          return null;
        };
      await tester.pumpWidget(_training(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('coach-suggest')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('program-suggest-submit')));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('program-suggest-error')), findsOneWidget);
      await tester.tap(find.byKey(const Key('program-suggest-retry')));
      await tester.pumpAndSettle();
      expect(api.programRequests, hasLength(2));
      expect(
        api.programRequests[0]['clientRequestId'],
        api.programRequests[1]['clientRequestId'],
      );
      await tester.tap(find.byKey(const Key('program-suggest-regenerate')));
      await tester.pumpAndSettle();
      expect(api.programRequests, hasLength(3));
      expect(
        api.programRequests[2]['clientRequestId'],
        isNot(api.programRequests[1]['clientRequestId']),
      );
    });
  });

  group('HealthCoachCard', () {
    Widget health(FakeInsightApi api) => ProviderScope(
      overrides: _overrides(api),
      child: const MaterialApp(
        home: Scaffold(body: SingleChildScrollView(child: HealthCoachCard())),
      ),
    );

    testWidgets('đánh giá + đánh giá lại', (tester) async {
      _tall(tester);
      final api = FakeInsightApi()
        ..health = _insight(domain: 'HEALTH', evaluation: _evalJson)
        ..refreshed = _insight(
          domain: 'HEALTH',
          evaluation: {..._evalJson, 'summary': 'Bản mới'},
          refreshesLeft: 1,
        );
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('health-coach-card')), findsOneWidget);
      expect(find.text('Đánh giá sức khỏe AI'), findsOneWidget);
      expect(find.textContaining('Tăng khối lượng ngực'), findsOneWidget);
      expect(find.text('Đánh giá lại (còn 2)'), findsOneWidget);
      expect(find.byKey(const Key('coach-suggest')), findsNothing);

      await tester.tap(find.byKey(const Key('coach-refresh')));
      await tester.pumpAndSettle();
      expect(find.textContaining('Bản mới'), findsOneWidget);
      expect(find.text('Đánh giá lại (còn 1)'), findsOneWidget);
    });

    testWidgets('refreshesLeft -1 (tắt hạn mức): nút không ghi số lượt', (
      tester,
    ) async {
      _tall(tester);
      final api = FakeInsightApi()
        ..health = _insight(
          domain: 'HEALTH',
          evaluation: _evalJson,
          refreshesLeft: -1,
        )
        ..refreshed = _insight(
          domain: 'HEALTH',
          evaluation: {..._evalJson, 'summary': 'Bản mới'},
          refreshesLeft: -1,
        );
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      expect(find.text('Đánh giá lại'), findsOneWidget);
      await tester.tap(find.byKey(const Key('coach-refresh')));
      await tester.pumpAndSettle();
      expect(find.textContaining('Bản mới'), findsOneWidget);
      expect(find.text('Đánh giá lại'), findsOneWidget);
    });

    testWidgets('hết lượt: báo lỗi, giữ nội dung cũ', (tester) async {
      _tall(tester);
      final api = FakeInsightApi()
        ..health = _insight(domain: 'HEALTH', evaluation: _evalJson)
        ..refreshError = _api('AI_REFRESH_LIMIT', 429);
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('coach-refresh')));
      await tester.pump();
      await tester.pump();
      expect(find.text('Bạn đã hết lượt đánh giá lại hôm nay.'), findsOneWidget);
      expect(find.textContaining('Tăng khối lượng ngực'), findsOneWidget);
    });

    testWidgets('chưa đủ dữ liệu: hiện hướng dẫn', (tester) async {
      final api = FakeInsightApi()
        ..health = _insight(domain: 'HEALTH', hasActivePlan: false);
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('health-coach-empty')), findsOneWidget);
      expect(
        find.text(
          'Chưa đủ dữ liệu để đánh giá. Hãy ghi buổi tập, thực đơn hoặc cân nặng.',
        ),
        findsOneWidget,
      );
    });

    testWidgets('evaluationError: thông báo ngắn', (tester) async {
      final api = FakeInsightApi()
        ..health = _insight(domain: 'HEALTH', error: 'AI_RATE_LIMITED');
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('coach-evaluation-error')), findsOneWidget);
      expect(find.byKey(const Key('health-coach-empty')), findsNothing);
    });

    testWidgets('AI_DISABLED: ẩn cả thẻ', (tester) async {
      final api = FakeInsightApi()
        ..health = _insight(
          domain: 'HEALTH',
          hasActivePlan: false,
          error: 'AI_DISABLED',
        );
      await tester.pumpWidget(health(api));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('health-coach-card')), findsNothing);
    });
  });

  group('NutritionCoachCard + MealSuggestionSheet', () {
    late FakeInsightApi api;
    late ProviderContainer container;

    Future<void> pump(WidgetTester tester) async {
      _tall(tester);
      container = ProviderContainer(overrides: _overrides(api));
      addTearDown(container.dispose);
      await tester.pumpWidget(
        UncontrolledProviderScope(
          container: container,
          child: MaterialApp(
            home: Scaffold(
              body: Consumer(
                builder: (context, ref, _) {
                  final plan = ref.watch(mealPlanProvider).plan;
                  return plan == null
                      ? const SizedBox()
                      : SingleChildScrollView(
                          child: Column(
                            children: [
                              NutritionCoachCard(plan: plan),
                              Text('entries ${plan.entryCount}'),
                            ],
                          ),
                        );
                },
              ),
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();
    }

    setUp(() {
      api = FakeInsightApi()
        ..nutrition = _insight(
          domain: 'NUTRITION',
          hasActivePlan: false,
          canSuggest: true,
          reminders: [
            {'type': 'MISSING_MEAL', 'message': 'Chưa có bữa sáng'},
          ],
        )
        ..mealJson = mealSuggestionJson;
    });

    testWidgets('hiện nhắc nhở và nút "AI gợi ý thực đơn"', (tester) async {
      await pump(tester);
      expect(find.text('Chưa có bữa sáng'), findsOneWidget);
      expect(find.text('AI gợi ý thực đơn'), findsOneWidget);
    });

    testWidgets('áp dụng thành công: gọi apply, cập nhật thực đơn, đóng sheet', (
      tester,
    ) async {
      api.applyResult = _plan(today(), entries: 3);
      await pump(tester);
      await tester.tap(find.byKey(const Key('coach-suggest')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meals-4')));
      await tester.enterText(find.byKey(const Key('meal-avoid')), 'hải sản');
      await tester.pump();
      await tester.tap(find.byKey(const Key('meal-suggest-submit')));
      await tester.pumpAndSettle();

      final req = api.mealRequests.single;
      expect(req['mealsPerDay'], 4);
      expect(req['avoid'], 'hải sản');
      expect(req['mealTypes'], isNull); // ngày trống = cả ngày
      expect(find.text('Phở bò'), findsOneWidget);
      expect(find.text('Cơm gà'), findsOneWidget);
      expect(find.textContaining('1050'), findsOneWidget);

      await tester.tap(find.byKey(const Key('meal-suggest-apply')));
      await tester.pumpAndSettle();
      expect(api.applied, ['ms1']);
      expect(find.byKey(const Key('meal-suggest-apply')), findsNothing);
      expect(container.read(mealPlanProvider).plan!.entryCount, 3);
    });

    testWidgets('chỉ chọn bữa tối -> gửi mealTypes [DINNER]', (tester) async {
      await pump(tester);
      await tester.tap(find.byKey(const Key('coach-suggest')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('type-BREAKFAST')));
      await tester.tap(find.byKey(const Key('type-LUNCH')));
      await tester.pump();
      await tester.tap(find.byKey(const Key('meal-suggest-submit')));
      await tester.pumpAndSettle();
      expect(api.mealRequests.single['mealTypes'], ['DINNER']);
    });

    testWidgets('409 SUGGESTION_ALREADY_APPLIED: báo đã áp dụng, không đóng', (
      tester,
    ) async {
      api.applyError = _api('SUGGESTION_ALREADY_APPLIED', 409);
      await pump(tester);
      await tester.tap(find.byKey(const Key('coach-suggest')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-suggest-submit')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-suggest-apply')));
      await tester.pumpAndSettle();
      expect(
        find.text('Gợi ý này đã được áp dụng trước đó.'),
        findsOneWidget,
      );
      expect(find.byKey(const Key('meal-suggest-close')), findsOneWidget);
    });

    testWidgets('422 FOOD_INACTIVE: báo món không còn dùng được', (tester) async {
      api.applyError = _api('FOOD_INACTIVE', 422);
      await pump(tester);
      await tester.tap(find.byKey(const Key('coach-suggest')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-suggest-submit')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-suggest-apply')));
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('meal-apply-error')), findsOneWidget);
      expect(find.textContaining('không còn dùng được'), findsOneWidget);
      expect(find.byKey(const Key('meal-suggest-apply')), findsOneWidget);
    });
  });
}

/// Trễ GET /insights/training đến khi [gate] hoàn tất, để thấy trạng thái tải.
class _SlowApi extends FakeInsightApi {
  _SlowApi(this._inner, this._gate);

  final FakeInsightApi _inner;
  final Future<void> _gate;

  @override
  Future<Insight> trainingInsight() async {
    await _gate;
    return _inner.trainingInsight();
  }
}
