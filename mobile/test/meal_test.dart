import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/core/theme/app_theme.dart';
import 'package:mobile/features/ai/insight/data/insight_api.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/auth/data/auth_repository.dart';
import 'package:mobile/features/nutrition/food/data/food_api.dart';
import 'package:mobile/features/nutrition/food/data/food_models.dart';
import 'package:mobile/features/nutrition/food/presentation/food_detail_page.dart';
import 'package:mobile/features/nutrition/meal/application/meal_plan_controller.dart';
import 'package:mobile/features/nutrition/meal/data/meal_api.dart';
import 'package:mobile/features/nutrition/meal/data/meal_models.dart';
import 'package:mobile/features/nutrition/meal/presentation/meal_plan_page.dart';

import 'insight_fakes.dart';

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

class _SignedOut extends AuthController {
  @override
  Future<AuthState> build() async => const Unauthenticated();
}

Map<String, dynamic> _n(num kcal, [num p = 0, num c = 0, num f = 0]) => {
  'caloriesKcal': kcal,
  'proteinG': p,
  'carbsG': c,
  'fatG': f,
};

/// Mục theo contract docs/54 §3; mỗi khẩu phần = 200 kcal. [gram] = món có khẩu phần 100 g.
Map<String, dynamic> _entryJson(
  String id, {
  String meal = 'LUNCH',
  num servings = 1.5,
  bool eaten = false,
  bool gram = false,
  num? inputAmount,
}) => {
  'id': id,
  '_meal': meal,
  'foodId': gram ? 'food-g' : 'food-a',
  'foodName': 'Món A',
  'servingMultiplier': servings,
  'inputAmount': inputAmount,
  'inputUnit': inputAmount == null ? null : 'GRAM',
  'servingSize': gram ? 100 : null,
  'servingUnit': gram ? 'g' : null,
  'eaten': eaten,
  'note': null,
  'nutrition': _n(200 * servings, 10 * servings, 30 * servings, 4 * servings),
  'estimated': true,
};

Map<String, dynamic> _planJson(
  DateTime date, {
  List<Map<String, dynamic>> entries = const [],
  Map<String, dynamic>? target,
  String targetSource = 'CURRENT',
  List<Map<String, dynamic>> warnings = const [],
}) {
  num sum(String k) =>
      entries.fold<num>(0, (s, e) => s + ((e['nutrition'] as Map)[k] as num));
  final consumed = _n(
    sum('caloriesKcal'),
    sum('proteinG'),
    sum('carbsG'),
    sum('fatG'),
  );
  return {
    'id': entries.isEmpty ? null : 'plan-1',
    'planDate': isoDate(date),
    'targetSource': targetSource,
    'target': target,
    'consumed': consumed,
    'remaining': target == null
        ? null
        : {
            for (final k in ['caloriesKcal', 'proteinG', 'carbsG', 'fatG'])
              k: (target[k] as num) - (consumed[k] as num),
          },
    'warnings': warnings,
    'meals': [
      for (final (i, t) in MealType.values.indexed)
        {
          'id': 'm$i',
          'mealType': t.code,
          'sortOrder': 1,
          'entries': entries.where((e) => e['_meal'] == t.code).toList(),
        },
    ],
  };
}

MealPlan _plan(
  DateTime date, {
  List<Map<String, dynamic>> entries = const [],
  Map<String, dynamic>? target,
  String targetSource = 'CURRENT',
  List<Map<String, dynamic>> warnings = const [],
}) => MealPlan.fromJson(
  _planJson(
    date,
    entries: entries,
    target: target,
    targetSource: targetSource,
    warnings: warnings,
  ),
);

class _FakeMealApi implements MealApi {
  final gets = <String>[];
  final adds = <Map<String, Object?>>[];
  final updates = <Map<String, Object?>>[];
  final deletes = <String>[];

  /// Ngày (iso) → completer để điều khiển thứ tự response.
  final pending = <String, Completer<MealPlan>>{};
  final plans = <String, MealPlan>{};
  Object? failAdd;
  Object? failEaten;
  final eatenCalls = <String>[];

  @override
  Future<MealPlan> get(DateTime date) {
    final key = isoDate(date);
    gets.add(key);
    final c = pending.remove(key);
    if (c != null) return c.future;
    return Future.value(plans[key] ?? _plan(date));
  }

  @override
  Future<MealPlan> add({
    required DateTime date,
    required MealType mealType,
    int mealSortOrder = 1,
    required String foodId,
    required EntryAmount amount,
    String? note,
  }) async {
    adds.add({
      'date': isoDate(date),
      'mealType': mealType.code,
      'foodId': foodId,
      'servings': amount.servingMultiplier,
      'grams': amount.inputAmount,
    });
    final error = failAdd;
    if (error != null) {
      failAdd = null;
      throw error;
    }
    final plan = _plan(
      date,
      entries: [
        {
          ..._entryJson('e1', servings: amount.servingMultiplier ?? 1),
          '_meal': mealType.code,
        },
      ],
    );
    plans[isoDate(date)] = plan;
    return plan;
  }

  @override
  Future<MealPlan> update(
    DateTime date,
    String entryId, {
    MealType? mealType,
    EntryAmount? amount,
    String? note,
  }) async {
    updates.add({
      'date': isoDate(date),
      'id': entryId,
      'mealType': mealType,
      'servings': amount?.servingMultiplier,
      'grams': amount?.inputAmount,
    });
    return _plan(
      date,
      entries: [
        _entryJson(entryId, servings: amount?.servingMultiplier ?? 1.5),
      ],
    );
  }

  @override
  Future<MealPlan> setEntryEaten(String entryId, bool eaten) async {
    eatenCalls.add('$entryId=$eaten');
    return _setEaten((e) => e.id == entryId, eaten);
  }

  @override
  Future<MealPlan> setMealEaten(
    DateTime date,
    MealType mealType,
    bool eaten,
  ) async {
    eatenCalls.add('${mealType.code}=$eaten');
    return _setEaten((e) => e.mealType == mealType, eaten);
  }

  MealPlan _setEaten(bool Function(MealEntry) test, bool eaten) {
    final error = failEaten;
    if (error != null) {
      failEaten = null;
      throw error;
    }
    final key = isoDate(today());
    return plans[key] = plans[key]!.withEaten(test, eaten);
  }

  @override
  Future<MealPlan> delete(DateTime date, String entryId) async {
    deletes.add('${isoDate(date)}/$entryId');
    return _plan(date);
  }
}

class _FakeFoodApi extends Fake implements FoodApi {
  static FoodSummary _food(String id, {double? grams}) => FoodSummary.fromJson({
    'id': id,
    'name': 'Món ${id.substring(5).toUpperCase()}',
    'category': 'Danh mục',
    'serving': {'amount': 1, 'unit': 'phần', 'gramsPerServing': grams},
    'nutritionPerServing': {
      'caloriesKcal': 200,
      'proteinG': 10,
      'carbsG': 30,
      'fatG': 4,
    },
    'estimated': true,
    'favorite': false,
    'media': [],
  });

  @override
  Future<FoodPage> search(
    FoodQuery query, {
    required int page,
    int size = FoodApi.pageSize,
  }) async => FoodPage(
    items: [_food('food-a'), _food('food-g', grams: 100)],
    totalItems: 2,
    hasNext: false,
  );

  @override
  Future<FoodDetail> detail(String id) => throw UnimplementedError();

  @override
  Future<List<FoodCategory>> categories() async => const [];
}

List<Override> _overrides(_FakeMealApi api, {bool signedIn = true}) => [
  authControllerProvider.overrideWith(
    signedIn ? _SignedIn.new : _SignedOut.new,
  ),
  mealApiProvider.overrideWithValue(api),
  foodApiProvider.overrideWithValue(_FakeFoodApi()),
  insightApiProvider.overrideWithValue(FakeInsightApi()),
];

Widget _app(_FakeMealApi api) => ProviderScope(
  overrides: _overrides(api),
  child: MaterialApp(theme: AppTheme.light(), home: const MealPlanPage()),
);

/// Màn đủ cao để thấy cả bốn bữa (ListView chỉ dựng phần đang hiện).
void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(1080, 3200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

Future<void> _settle(ProviderContainer c) async {
  await c.read(authControllerProvider.future);
  for (var i = 0; i < 5; i++) {
    await Future<void>.delayed(Duration.zero);
  }
}

void main() {
  group('Dữ liệu thực đơn', () {
    test('eaten: đọc từ JSON, thiếu thì cộng từ các món đã tích; mã bữa lạ bị bỏ qua', () {
      final entries = [
        _entryJson('e1', eaten: true, servings: 1),
        _entryJson('e2', servings: 2),
      ];
      final json = _planJson(DateTime.utc(2026, 11, 5), entries: entries);
      expect(MealPlan.fromJson(json).eaten.kcal, 200);
      json['eaten'] = _n(999, 1, 2, 3);
      expect(MealPlan.fromJson(json).eaten.kcal, 999);
      (json['meals'] as List).add({
        'mealType': 'BRUNCH',
        'sortOrder': 9,
        'entries': [_entryJson('e9')],
      });
      expect(MealPlan.fromJson(json).entryCount, 2);
    });

    test('withEaten cập nhật eaten cục bộ, consumed giữ nguyên', () {
      final plan = _plan(
        DateTime.utc(2026, 11, 5),
        entries: [_entryJson('e1', servings: 1), _entryJson('e2', servings: 2)],
      );
      expect(plan.eaten.kcal, 0);
      final next = plan.withEaten((e) => e.id == 'e2', true);
      expect(next.eaten.kcal, 400);
      expect(next.consumed.kcal, plan.consumed.kcal);
      expect(next.withEaten((e) => e.id == 'e2', false).eaten.kcal, 0);
    });

    test('đọc contract: target/consumed/remaining/warnings/entries', () {
      final plan = MealPlan.fromJson(
        _planJson(
          DateTime.utc(2026, 11, 5),
          entries: [
            _entryJson('e1', gram: true, servings: 1.5, inputAmount: 150),
          ],
          target: _n(2200, 130, 270, 65),
          targetSource: 'SNAPSHOT',
          warnings: [
            {'code': 'CALORIES_OVER', 'overBy': 120.5, 'targetValue': 2200},
          ],
        ),
      );
      expect(plan.id, 'plan-1');
      expect(plan.date, DateTime.utc(2026, 11, 5));
      expect(plan.isSnapshot, isTrue);
      expect(plan.target!.kcal, 2200);
      expect(plan.consumed.kcal, 300);
      expect(plan.remaining!.kcal, 1900);
      expect(plan.warnings.single.text, 'Vượt calo 120,5 kcal');
      final e = plan.meals[MealType.lunch]!.single;
      expect(e.servingMultiplier, 1.5);
      expect(e.inputAmount, 150);
      expect(e.inputUnit, 'GRAM');
      expect(e.enteredByGram, isTrue);
      expect(e.gramsPerServing, 100);
      expect(e.nutrition.kcal, 300);
      expect(e.perServing.kcal, 200);
      expect(e.estimated, isTrue);
      expect(plan.meals[MealType.breakfast], isEmpty);
    });

    test('chưa có plan: id null, target null', () {
      final plan = _plan(DateTime.utc(2026, 11, 5));
      expect(plan.id, isNull);
      expect(plan.target, isNull);
      expect(plan.remaining, isNull);
      expect(plan.warnings, isEmpty);
      expect(plan.entryCount, 0);
    });

    test('khẩu phần: > 0, ≤ 20, tối đa 2 chữ số lẻ, nhận dấu phẩy', () {
      expect(parseServings('1,5'), 1.5);
      expect(parseServings('0.25'), 0.25);
      expect(parseServings('20'), 20);
      expect(parseServings(' 2 '), 2);
      for (final bad in [
        '0',
        '0,00',
        '20,01',
        '21',
        '1,234',
        '-1',
        'abc',
        '',
        '1e1',
      ]) {
        expect(parseServings(bad), isNull, reason: bad);
      }
      expect(previewKcal(1.5, 200), 300);
      expect(previewKcal(0.33, 314), 103.62);
    });

    test('gram: 0,1–5000, nhận dấu phẩy', () {
      expect(parseGrams('150,5'), 150.5);
      expect(parseGrams('0.1'), 0.1);
      expect(parseGrams('5000'), 5000);
      for (final bad in ['0', '0,09', '5001', '-1', 'abc', '', '1,234']) {
        expect(parseGrams(bad), isNull, reason: bad);
      }
    });
  });

  group('MealPlanController', () {
    test(
      'đổi ngày nhanh: response ngày cũ về muộn không ghi đè ngày mới',
      () async {
        final api = _FakeMealApi();
        final c = ProviderContainer(overrides: _overrides(api));
        addTearDown(c.dispose);
        c.listen(mealPlanProvider, (_, _) {});
        await _settle(c);

        final d1 = addDays(today(), -1);
        final d2 = addDays(today(), -2);
        final slow = api.pending[isoDate(d1)] = Completer();
        final fast = api.pending[isoDate(d2)] = Completer();
        final controller = c.read(mealPlanProvider.notifier);
        controller.setDate(d1);
        controller.setDate(d2);
        fast.complete(_plan(d2));
        await _settle(c);
        slow.complete(_plan(d1, entries: [_entryJson('old')]));
        await _settle(c);

        final state = c.read(mealPlanProvider);
        expect(state.date, d2);
        expect(state.plan!.date, d2);
        expect(state.plan!.entryCount, 0);
      },
    );

    test('kết quả ghi của ngày khác không thay thực đơn đang xem', () async {
      final api = _FakeMealApi();
      final c = ProviderContainer(overrides: _overrides(api));
      addTearDown(c.dispose);
      c.listen(mealPlanProvider, (_, _) {});
      await _settle(c);
      final controller = c.read(mealPlanProvider.notifier);

      final yesterday = addDays(today(), -1);
      await controller.add(
        date: yesterday,
        mealType: MealType.lunch,
        foodId: 'food-a',
        amount: const EntryAmount.servings(1),
      );
      expect(c.read(mealPlanProvider).date, today());
      expect(c.read(mealPlanProvider).plan!.entryCount, 0);
      expect(api.adds.single['date'], isoDate(yesterday));
    });

    test('"Đã ăn cả bữa" lỗi: hoàn tác đúng trạng thái từng món, không lật tất cả', () async {
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [
          _entryJson('e1', eaten: true),
          _entryJson('e2'),
        ],
      );
      final c = ProviderContainer(overrides: _overrides(api));
      addTearDown(c.dispose);
      c.listen(mealPlanProvider, (_, _) {});
      await _settle(c);
      api.failEaten = const NetworkException();
      final controller = c.read(mealPlanProvider.notifier);
      await expectLater(
        controller.setMealEaten(MealType.lunch, true),
        throwsA(isA<NetworkException>()),
      );
      final entries = c.read(mealPlanProvider).plan!.meals[MealType.lunch]!;
      expect(entries.map((e) => e.eaten), [true, false]);
      expect(c.read(mealPlanProvider).plan!.eaten.kcal, 300);
    });

    test('chưa đăng nhập: không gọi API, không có dữ liệu cũ', () async {
      final api = _FakeMealApi();
      final c = ProviderContainer(overrides: _overrides(api, signedIn: false));
      addTearDown(c.dispose);
      c.listen(mealPlanProvider, (_, _) {});
      await _settle(c);
      final state = c.read(mealPlanProvider);
      expect(state.plan, isNull);
      expect(state.error, isA<SessionExpiredException>());
      expect(api.gets, isEmpty);
    });

    test('canWrite: tối đa 7 ngày tới', () async {
      final api = _FakeMealApi();
      final c = ProviderContainer(overrides: _overrides(api));
      addTearDown(c.dispose);
      final controller = c.read(mealPlanProvider.notifier);
      expect(controller.canWrite(addDays(today(), 7)), isTrue);
      expect(controller.canWrite(addDays(today(), 8)), isFalse);
      expect(controller.canWrite(addDays(today(), -400)), isTrue);
    });
  });

  group('MealApi đường dẫn', () {
    test('thêm/sửa/xóa dùng ngày trên path, gram gửi inputUnit GRAM', () async {
      final auth = _RecordingAuth();
      final api = MealApi(auth);
      final d = DateTime.utc(2026, 11, 5);
      await api.add(
        date: d,
        mealType: MealType.dinner,
        foodId: 'f1',
        amount: const EntryAmount.grams(150),
      );
      await api.update(d, 'e 1', amount: const EntryAmount.servings(2));
      await api.delete(d, 'e1');
      await api.setEntryEaten('e1', true);
      expect(auth.calls, [
        'POST /api/v1/meal-plans/2026-11-05/entries',
        'PUT /api/v1/meal-plans/2026-11-05/entries/e%201',
        'DELETE /api/v1/meal-plans/2026-11-05/entries/e1',
        'GET /api/v1/meal-plans?date=2026-11-05',
        'PUT /api/v1/meal-plans/entries/e1/eaten',
      ]);
      expect(auth.bodies[0], {
        'mealType': 'DINNER',
        'mealSortOrder': 1,
        'foodId': 'f1',
        'inputAmount': 150.0,
        'inputUnit': 'GRAM',
      });
      expect(auth.bodies[1], {'servingMultiplier': 2.0});
    });
  });

  group('Màn thực đơn', () {
    testWidgets('chưa có mục tiêu: không hiện 0 kcal như mục tiêu thật', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      expect(find.text('Tổng 0 kcal'), findsOneWidget);
      expect(find.textContaining('Chưa có mục tiêu'), findsOneWidget);
      expect(find.byKey(const Key('meal-remaining')), findsNothing);
      expect(find.byKey(const Key('meal-warning-banner')), findsNothing);
      for (final t in MealType.values) {
        expect(find.text(t.label), findsOneWidget);
      }
    });

    testWidgets('vượt mục tiêu: banner cảnh báo, remaining âm hiện "Vượt"', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [_entryJson('e1', servings: 10)],
        target: _n(1800, 100, 200, 60),
        targetSource: 'SNAPSHOT',
        warnings: [
          {'code': 'CALORIES_OVER', 'overBy': 200, 'targetValue': 1800},
          {'code': 'CARBS_OVER', 'overBy': 100, 'targetValue': 200},
        ],
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      expect(
        find.text('Tổng 2.000 kcal / Mục tiêu 1.800 kcal'),
        findsOneWidget,
      );
      expect(find.byKey(const Key('meal-warning-banner')), findsOneWidget);
      expect(find.text('Vượt calo 200 kcal'), findsOneWidget);
      expect(find.text('Vượt tinh bột 100 g'), findsOneWidget);
      expect(find.text('Vượt 200 kcal so với mục tiêu'), findsOneWidget);
      expect(find.text('Vượt 100 g'), findsOneWidget); // tinh bột 300/200
      expect(find.text('Theo mục tiêu đã lưu của ngày này.'), findsOneWidget);
    });

    testWidgets('chưa vượt: còn lại dương, không banner, mục tiêu hiện tại', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [_entryJson('e1', servings: 1)],
        target: _n(1800, 100, 200, 60),
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      expect(find.text('Còn lại 1.600 kcal'), findsOneWidget);
      expect(find.byKey(const Key('meal-warning-banner')), findsNothing);
      expect(find.text('So với mục tiêu hiện tại.'), findsOneWidget);
    });

    testWidgets('tích món: cờ đổi, tổng của server giữ nguyên', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [_entryJson('e1'), _entryJson('e2', servings: 1)],
        target: _n(1800, 100, 200, 60),
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      expect(find.text('Tổng 500 kcal / Mục tiêu 1.800 kcal'), findsOneWidget);

      await tester.tap(find.byKey(const Key('meal-eaten-e1')));
      await tester.pumpAndSettle();
      expect(api.eatenCalls, ['e1=true']);
      expect(
        tester.widget<Checkbox>(find.byKey(const Key('meal-eaten-e1'))).value,
        isTrue,
      );
      expect(find.text('Tổng 500 kcal / Mục tiêu 1.800 kcal'), findsOneWidget);

      await tester.tap(find.byKey(const Key('meal-eaten-e1')));
      await tester.pumpAndSettle();
      expect(api.eatenCalls, ['e1=true', 'e1=false']);
    });

    testWidgets('Đã ăn cả bữa rồi Bỏ đánh dấu', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [_entryJson('e1'), _entryJson('e2', servings: 1)],
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-eat-all-LUNCH')));
      await tester.pumpAndSettle();
      expect(api.eatenCalls, ['LUNCH=true']);
      expect(find.text('Bỏ đánh dấu'), findsOneWidget);
      for (final id in ['e1', 'e2']) {
        expect(
          tester.widget<Checkbox>(find.byKey(Key('meal-eaten-$id'))).value,
          isTrue,
        );
      }

      await tester.tap(find.byKey(const Key('meal-eat-all-LUNCH')));
      await tester.pumpAndSettle();
      expect(api.eatenCalls, ['LUNCH=true', 'LUNCH=false']);
    });

    testWidgets('lỗi khi tích: trả lại ô tích và báo lỗi', (tester) async {
      _tall(tester);
      final api = _FakeMealApi()..failEaten = const NetworkException();
      api.plans[isoDate(today())] = _plan(today(), entries: [_entryJson('e1')]);
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-eaten-e1')));
      await tester.pumpAndSettle();
      expect(
        tester.widget<Checkbox>(find.byKey(const Key('meal-eaten-e1'))).value,
        isFalse,
      );
      expect(find.byType(SnackBar), findsOneWidget);
    });

    testWidgets('ngày tương lai: không tích được', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(addDays(today(), 1))] = _plan(
        addDays(today(), 1),
        entries: [_entryJson('e1')],
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-next-day')));
      await tester.pumpAndSettle();

      final box = tester.widget<Checkbox>(
        find.byKey(const Key('meal-eaten-e1')),
      );
      expect(box.onChanged, isNull);
      expect(find.byKey(const Key('meal-eat-all-LUNCH')), findsNothing);
      expect(api.eatenCalls, isEmpty);
    });

    testWidgets('thêm món: chọn món, nhập 1,5 phần, gửi đúng một lần', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-add-LUNCH')));
      await tester.pumpAndSettle();
      expect(find.text('Chọn món'), findsOneWidget);
      await tester.tap(find.byKey(const Key('food-food-a')));
      await tester.pumpAndSettle();

      await tester.enterText(find.byKey(const Key('meal-servings')), '1,5');
      await tester.pump();
      expect(find.text('Xem trước: 300 kcal'), findsOneWidget);
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();

      expect(api.adds, hasLength(1));
      expect(api.adds.single['servings'], 1.5);
      expect(api.adds.single['grams'], isNull);
      expect(api.adds.single['mealType'], 'LUNCH');
      expect(api.adds.single['date'], isoDate(today()));
      expect(find.byKey(const Key('meal-submit')), findsNothing);
      expect(find.byKey(const Key('meal-entry-e1')), findsOneWidget);
    });

    testWidgets('món không có khẩu phần gram: ẩn tab Gram', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-add-LUNCH')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('food-food-a')));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('meal-servings')), findsOneWidget);
      expect(find.byKey(const Key('meal-amount-mode')), findsNothing);
      expect(find.byKey(const Key('meal-tab-gram')), findsNothing);
      await tester.tap(find.byKey(const Key('meal-weigh')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const Key('meal-portion-weight')),
        '300',
      );
      await tester.enterText(find.byKey(const Key('meal-grams')), '125,5');
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.byKey(const Key('meal-submit')));
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();
      expect(api.adds.single['servings'], 0.42);
      expect(api.adds.single['grams'], isNull);
    });

    testWidgets('món có khẩu phần gram: tab Gram gửi inputAmount', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-add-LUNCH')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('food-food-g')));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('meal-tab-gram')), findsOneWidget);
      await tester.tap(find.byKey(const Key('meal-tab-gram')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('meal-grams')), '150');
      await tester.pump();
      expect(find.text('Xem trước: 300 kcal'), findsOneWidget);
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();

      expect(api.adds.single['grams'], 150);
      expect(api.adds.single['servings'], isNull);
    });

    testWidgets('GRAM_NOT_SUPPORTED: báo lỗi dễ hiểu, giữ form', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi()
        ..failAdd = ApiException(
          'raw',
          statusCode: 422,
          code: 'GRAM_NOT_SUPPORTED',
        );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-add-LUNCH')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('food-food-g')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-tab-gram')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('meal-entry-error')), findsOneWidget);
      expect(find.textContaining('chưa hỗ trợ nhập theo gram'), findsOneWidget);
      expect(find.byKey(const Key('meal-submit')), findsOneWidget);
    });

    testWidgets('mất mạng khi thêm: giữ form, báo kiểm tra, tải lại thực đơn', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi()..failAdd = const NetworkException();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      final getsBefore = api.gets.length;

      await tester.tap(find.byKey(const Key('meal-add-DINNER')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('food-food-a')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('meal-servings')), '2');
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('meal-entry-error')), findsOneWidget);
      expect(find.textContaining('kiểm tra trước khi gửi lại'), findsOneWidget);
      expect(find.byKey(const Key('meal-submit')), findsOneWidget);
      expect(api.gets.length, greaterThan(getsBefore));
      expect(api.adds, hasLength(1));
    });

    testWidgets('khẩu phần sai: nút lưu bị khóa, không gửi', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-add-SNACK')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('food-food-a')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('meal-servings')), '0');
      await tester.pump();
      final button = tester.widget<ButtonStyleButton>(
        find.byKey(const Key('meal-submit')),
      );
      expect(button.onPressed, isNull);
      expect(api.adds, isEmpty);
    });

    testWidgets('bấm món mở chi tiết món, không mở sheet sửa', (tester) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(today(), entries: [_entryJson('e1')]);
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-entry-e1')));
      await tester.pumpAndSettle();

      expect(find.byType(FoodDetailPage), findsOneWidget);
      expect(find.byKey(const Key('meal-servings')), findsNothing);
    });

    testWidgets('sửa mục: chỉ gửi số phần đã đổi, ngày trên path', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(today(), entries: [_entryJson('e1')]);
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-edit-e1')));
      await tester.pumpAndSettle();
      await tester.enterText(find.byKey(const Key('meal-servings')), '1');
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();

      expect(api.updates.single, {
        'date': isoDate(today()),
        'id': 'e1',
        'mealType': null,
        'servings': 1.0,
        'grams': null,
      });
      expect(find.byKey(const Key('meal-submit')), findsNothing);
    });

    testWidgets('sửa mục nhập gram: mở sẵn tab Gram với số gam cũ', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(
        today(),
        entries: [
          _entryJson('e1', gram: true, inputAmount: 150, servings: 1.5),
        ],
      );
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();
      expect(find.textContaining('150 g'), findsWidgets);

      await tester.tap(find.byKey(const Key('meal-edit-e1')));
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<TextField>(find.byKey(const Key('meal-grams')))
            .controller!
            .text,
        '150',
      );
      await tester.enterText(find.byKey(const Key('meal-grams')), '200');
      await tester.tap(find.byKey(const Key('meal-submit')));
      await tester.pumpAndSettle();
      expect(api.updates.single['grams'], 200);
      expect(api.updates.single['servings'], isNull);
    });

    testWidgets('xóa mục: xác nhận rồi gọi DELETE đúng ngày/id', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeMealApi();
      api.plans[isoDate(today())] = _plan(today(), entries: [_entryJson('e1')]);
      await tester.pumpWidget(_app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('meal-edit-e1')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-delete')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('meal-delete-confirm')));
      await tester.pumpAndSettle();

      expect(api.deletes, ['${isoDate(today())}/e1']);
      expect(find.byKey(const Key('meal-entry-e1')), findsNothing);
    });
  });
}

class _RecordingAuth extends Fake implements AuthRepository {
  final calls = <String>[];
  final bodies = <Object?>[];

  @override
  Future<Map<String, dynamic>?> authorizedRequest(
    String method,
    String path, {
    Object? body,
    Duration timeout = const Duration(seconds: 15),
    Map<String, String>? headers,
  }) async {
    calls.add('$method $path');
    bodies.add(body);
    // DELETE 204: không body -> API tải lại bằng GET.
    if (method == 'DELETE') return null;
    return {'planDate': '2026-11-05', 'meals': <Object>[], 'consumed': _n(0)};
  }
}
