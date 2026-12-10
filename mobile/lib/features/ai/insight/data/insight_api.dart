import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import '../../../nutrition/meal/data/meal_models.dart';
import 'insight_models.dart';

/// Đánh giá và gợi ý có thể gọi AI nên chờ lâu hơn API thường (backend chờ AI tối đa ~40 giây).
const insightTimeout = Duration(seconds: 50);

/// /api/v1/ai (docs/45 §4, §11.2). AI không tự ghi dữ liệu: chỉ [applyMealSuggestion] ghi thực đơn,
/// và chỉ khi người dùng bấm "Áp dụng".
class InsightApi {
  InsightApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/ai';

  Future<Map<String, dynamic>> _call(
    String method,
    String path, {
    Object? body,
  }) async => (await _auth.authorizedRequest(
    method,
    path,
    body: body,
    timeout: insightTimeout,
  ))!;

  Future<Insight> trainingInsight() async =>
      Insight.fromJson(await _call('GET', '$_base/insights/training'));

  Future<Insight> refreshTraining() async =>
      Insight.fromJson(await _call('POST', '$_base/insights/training/refresh'));

  Future<Insight> nutritionInsight(DateTime date) async => Insight.fromJson(
    await _call('GET', '$_base/insights/nutrition?date=${isoDate(date)}'),
  );

  Future<Insight> refreshNutrition(DateTime date) async => Insight.fromJson(
    await _call(
      'POST',
      '$_base/insights/nutrition/refresh',
      body: {'date': isoDate(date)},
    ),
  );

  /// Cùng [clientRequestId] → server trả lại đúng kết quả đã lưu, không gọi AI lần nữa.
  Future<ProgramSuggestion> suggestProgram({
    required int daysPerWeek,
    required ProgramEquipment equipment,
    required int sessionMinutes,
    required String clientRequestId,
  }) async => ProgramSuggestion.fromJson(
    await _call(
      'POST',
      '$_base/program-suggestions',
      body: {
        'daysPerWeek': daysPerWeek,
        'equipment': equipment.code,
        'sessionMinutes': sessionMinutes,
        'clientRequestId': clientRequestId,
      },
    ),
  );

  Future<MealSuggestion> suggestMeal({
    required DateTime date,
    List<MealType>? mealTypes,
    int? mealsPerDay,
    String? avoid,
    required String clientRequestId,
  }) async => MealSuggestion.fromJson(
    await _call(
      'POST',
      '$_base/meal-suggestions',
      body: {
        'date': isoDate(date),
        if (mealTypes != null && mealTypes.isNotEmpty)
          'mealTypes': [for (final t in mealTypes) t.code],
        'mealsPerDay': ?mealsPerDay,
        if (avoid != null && avoid.trim().isNotEmpty) 'avoid': avoid.trim(),
        'clientRequestId': clientRequestId,
      },
    ),
  );

  /// Trả thực đơn ngày đó sau khi thêm các món (MealPlanView).
  Future<MealPlan> applyMealSuggestion(String id) async => MealPlan.fromJson(
    await _call(
      'POST',
      '$_base/meal-suggestions/${Uri.encodeComponent(id)}/apply',
    ),
  );
}

final insightApiProvider = Provider<InsightApi>(
  (ref) => InsightApi(ref.watch(authRepositoryProvider)),
);
