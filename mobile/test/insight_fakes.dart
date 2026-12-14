import 'package:mobile/features/ai/insight/data/insight_api.dart';
import 'package:mobile/features/ai/insight/data/insight_models.dart';
import 'package:mobile/features/nutrition/meal/data/meal_models.dart';

/// Insight không có nhắc nhở, không đánh giá, không gợi ý: thẻ không hiện gì.
Map<String, dynamic> emptyInsightJson(String domain) => {
  'domain': domain,
  'hasActivePlan': true,
  'reminders': [],
  'evaluation': null,
  'evaluationError': null,
  'refreshesLeft': 2,
  'suggestionsLeft': 3,
  'canSuggest': false,
};

/// Fake API gợi ý. Mặc định trả thẻ rỗng; test chỉnh các trường để dựng từng trạng thái.
class FakeInsightApi implements InsightApi {
  Object? Function()? onTraining;
  Object? Function()? onNutrition;
  Object? Function()? onHealth;
  Map<String, dynamic> training = emptyInsightJson('TRAINING');
  Map<String, dynamic> nutrition = emptyInsightJson('NUTRITION');
  Map<String, dynamic> health = emptyInsightJson('HEALTH');
  Map<String, dynamic>? refreshed;
  Object? refreshError;
  Object? Function(String requestId)? onProgram;
  Object? Function(String requestId)? onMeal;
  Map<String, dynamic>? programJson;
  Map<String, dynamic>? mealJson;
  Object? applyError;
  MealPlan? applyResult;

  int trainingCalls = 0;
  final programRequests = <Map<String, Object?>>[];
  final mealRequests = <Map<String, Object?>>[];
  final applied = <String>[];

  @override
  Future<Insight> trainingInsight() async {
    trainingCalls++;
    final e = onTraining?.call();
    if (e != null) throw e;
    return Insight.fromJson(training);
  }

  @override
  Future<Insight> nutritionInsight(DateTime date) async {
    final e = onNutrition?.call();
    if (e != null) throw e;
    return Insight.fromJson(nutrition);
  }

  @override
  Future<Insight> healthInsight() async {
    final e = onHealth?.call();
    if (e != null) throw e;
    return Insight.fromJson(health);
  }

  @override
  Future<Insight> refreshHealth() async {
    if (refreshError != null) throw refreshError!;
    return Insight.fromJson(refreshed ?? health);
  }

  @override
  Future<ProgramSuggestion> suggestProgram({
    required int daysPerWeek,
    required ProgramEquipment equipment,
    required int sessionMinutes,
    required String clientRequestId,
  }) async {
    programRequests.add({
      'daysPerWeek': daysPerWeek,
      'equipment': equipment.code,
      'sessionMinutes': sessionMinutes,
      'clientRequestId': clientRequestId,
    });
    final e = onProgram?.call(clientRequestId);
    if (e != null) throw e;
    return ProgramSuggestion.fromJson(programJson!);
  }

  @override
  Future<MealSuggestion> suggestMeal({
    required DateTime date,
    List<MealType>? mealTypes,
    int? mealsPerDay,
    String? avoid,
    required String clientRequestId,
  }) async {
    mealRequests.add({
      'mealTypes': mealTypes?.map((t) => t.code).toList(),
      'mealsPerDay': mealsPerDay,
      'avoid': avoid,
      'clientRequestId': clientRequestId,
    });
    final e = onMeal?.call(clientRequestId);
    if (e != null) throw e;
    return MealSuggestion.fromJson(mealJson!);
  }

  @override
  Future<MealPlan> applyMealSuggestion(String id) async {
    applied.add(id);
    if (applyError != null) throw applyError!;
    return applyResult!;
  }
}

const programSuggestionJson = {
  'id': 'ps1',
  'name': 'Toàn thân 3 buổi – tạ đơn',
  'description': 'Giáo án nền tảng',
  'rationale': 'Phù hợp người mới, tập tại nhà.',
  'days': [
    {
      'name': 'Buổi A – Thân trên',
      'exercises': [
        {
          'exerciseId': 'ex1',
          'exerciseName': 'Đẩy tạ đơn',
          'thumbnailUrl': null,
          'muscleGroup': 'CHEST',
          'targetSets': 3,
          'targetReps': 10,
          'restSeconds': 90,
        },
        {
          'exerciseId': 'ex2',
          'exerciseName': 'Chèo tạ đơn',
          'thumbnailUrl': '/media/ex2.jpg',
          'muscleGroup': 'BACK',
          'targetSets': 4,
          'targetReps': 12,
          'restSeconds': 60,
        },
      ],
    },
    {
      'name': 'Buổi B – Chân',
      'exercises': [
        {
          'exerciseId': 'ex3',
          'exerciseName': 'Squat',
          'targetSets': 3,
          'targetReps': 15,
          'restSeconds': 60,
        },
      ],
    },
  ],
  'suggestionsLeft': 2,
};

const mealSuggestionJson = {
  'id': 'ms1',
  'date': '2026-12-06',
  'rationale': 'Đủ đạm, ít béo.',
  'meals': [
    {
      'mealType': 'BREAKFAST',
      'items': [
        {
          'foodId': 'f1',
          'foodName': 'Phở bò',
          'imageUrl': null,
          'servings': 1.0,
          'kcal': 450.0,
          'protein': 25.0,
          'carbs': 55.0,
          'fat': 12.0,
        },
      ],
    },
    {
      'mealType': 'DINNER',
      'items': [
        {
          'foodId': 'f2',
          'foodName': 'Cơm gà',
          'imageUrl': 'https://x/y.jpg',
          'servings': 1.5,
          'kcal': 600.0,
          'protein': 40.0,
          'carbs': 70.0,
          'fat': 15.0,
        },
      ],
    },
  ],
  'totals': {'kcal': 1050.0, 'protein': 65.0, 'carbs': 125.0, 'fat': 27.0},
  'target': {'kcal': 2200.0, 'protein': 130.0, 'carbs': 260.0, 'fat': 65.0},
  'applied': false,
  'suggestionsLeft': 2,
};
