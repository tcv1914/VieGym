import '../../../../core/format/date_format.dart';
import '../../../workout/program/application/program_draft.dart';

/// docs/45 §11.2. Số liệu gợi ý thực đơn dùng khóa ngắn (kcal/protein/carbs/fat).
double _num(Object? v) => (v as num).toDouble();

class InsightReminder {
  const InsightReminder({required this.type, required this.message});

  factory InsightReminder.fromJson(Map<String, dynamic> json) =>
      InsightReminder(
        type: json['type'] as String,
        message: json['message'] as String,
      );

  /// TODAY_SESSION | MISSED_SESSIONS | STREAK | NEW_PR | NO_SCHEDULE_NEXT_WEEK |
  /// MISSING_MEAL | KCAL_LOW | KCAL_HIGH | PROTEIN_LOW
  final String type;
  final String message;
}

class InsightEvaluation {
  const InsightEvaluation({
    required this.summary,
    required this.points,
    required this.generatedAt,
  });

  factory InsightEvaluation.fromJson(Map<String, dynamic> json) =>
      InsightEvaluation(
        summary: json['summary'] as String,
        points: [for (final p in (json['points'] as List? ?? const [])) '$p'],
        generatedAt: DateTime.parse(json['generatedAt'] as String).toLocal(),
      );

  final String summary;
  final List<String> points;
  final DateTime generatedAt;
}

class Insight {
  const Insight({
    required this.domain,
    required this.hasActivePlan,
    required this.reminders,
    this.evaluation,
    this.evaluationError,
    required this.refreshesLeft,
    required this.suggestionsLeft,
    required this.canSuggest,
    this.personalizationEnabled = true,
  });

  factory Insight.fromJson(Map<String, dynamic> json) => Insight(
    domain: json['domain'] as String,
    hasActivePlan: json['hasActivePlan'] as bool? ?? false,
    reminders: [
      for (final r in (json['reminders'] as List? ?? const []))
        InsightReminder.fromJson(r as Map<String, dynamic>),
    ],
    evaluation: json['evaluation'] == null
        ? null
        : InsightEvaluation.fromJson(
            json['evaluation'] as Map<String, dynamic>,
          ),
    evaluationError: json['evaluationError'] as String?,
    refreshesLeft: (json['refreshesLeft'] as num?)?.toInt() ?? 0,
    suggestionsLeft: (json['suggestionsLeft'] as num?)?.toInt() ?? 0,
    canSuggest: json['canSuggest'] as bool? ?? false,
    personalizationEnabled: json['personalizationEnabled'] as bool? ?? true,
  );

  final String domain;
  final bool hasActivePlan;
  final List<InsightReminder> reminders;
  final InsightEvaluation? evaluation;

  /// AI_RATE_LIMITED | AI_UNAVAILABLE | AI_DISABLED | AI_INVALID_OUTPUT | null.
  final String? evaluationError;
  final int refreshesLeft;
  final int suggestionsLeft;
  final bool canSuggest;

  /// false khi người dùng chưa đồng ý cá nhân hóa AI (docs/54 D9): hiện lời mời thay vì thẻ coach.
  final bool personalizationEnabled;
}

enum ProgramEquipment {
  gym('GYM', 'Phòng gym'),
  dumbbellHome('DUMBBELL_HOME', 'Tạ đơn tại nhà'),
  bodyweight('BODYWEIGHT', 'Không dụng cụ');

  const ProgramEquipment(this.code, this.label);

  final String code;
  final String label;
}

class SuggestedExercise {
  const SuggestedExercise({
    required this.exerciseId,
    required this.exerciseName,
    this.thumbnailUrl,
    this.muscleGroup,
    required this.targetSets,
    required this.targetReps,
    required this.restSeconds,
  });

  factory SuggestedExercise.fromJson(Map<String, dynamic> json) =>
      SuggestedExercise(
        exerciseId: json['exerciseId'] as String,
        exerciseName: json['exerciseName'] as String,
        thumbnailUrl: json['thumbnailUrl'] as String?,
        muscleGroup: json['muscleGroup'] as String?,
        targetSets: (json['targetSets'] as num).toInt(),
        targetReps: (json['targetReps'] as num).toInt(),
        restSeconds: (json['restSeconds'] as num).toInt(),
      );

  final String exerciseId;
  final String exerciseName;
  final String? thumbnailUrl;
  final String? muscleGroup;
  final int targetSets;
  final int targetReps;
  final int restSeconds;
}

class SuggestedDay {
  const SuggestedDay({required this.name, required this.exercises});

  factory SuggestedDay.fromJson(Map<String, dynamic> json) => SuggestedDay(
    name: json['name'] as String,
    exercises: [
      for (final e in (json['exercises'] as List))
        SuggestedExercise.fromJson(e as Map<String, dynamic>),
    ],
  );

  final String name;
  final List<SuggestedExercise> exercises;
}

class ProgramSuggestion {
  const ProgramSuggestion({
    required this.id,
    required this.name,
    this.description,
    this.rationale,
    required this.days,
    required this.suggestionsLeft,
  });

  factory ProgramSuggestion.fromJson(Map<String, dynamic> json) =>
      ProgramSuggestion(
        id: json['id'] as String,
        name: json['name'] as String,
        description: json['description'] as String?,
        rationale: json['rationale'] as String?,
        days: [
          for (final d in (json['days'] as List))
            SuggestedDay.fromJson(d as Map<String, dynamic>),
        ],
        suggestionsLeft: (json['suggestionsLeft'] as num?)?.toInt() ?? 0,
      );

  final String id;
  final String name;
  final String? description;
  final String? rationale;
  final List<SuggestedDay> days;
  final int suggestionsLeft;

  /// Bản nháp cho form giáo án (tạo mới). Người dùng sửa rồi lưu qua POST /workout-programs.
  ProgramDraft toDraft() => ProgramDraft(
    name: name,
    description: description ?? '',
    days: [
      for (final d in days)
        DraftDay(
          name: d.name,
          exercises: [
            for (final e in d.exercises)
              DraftExercise(
                exerciseId: e.exerciseId,
                exerciseName: e.exerciseName,
                thumbnailUrl: e.thumbnailUrl,
                sets: '${e.targetSets}',
                reps: '${e.targetReps}',
                rest: '${e.restSeconds}',
              ),
          ],
        ),
    ],
  );
}

class SuggestionTotals {
  const SuggestionTotals({
    required this.kcal,
    required this.protein,
    required this.carbs,
    required this.fat,
  });

  factory SuggestionTotals.fromJson(Map<String, dynamic> json) =>
      SuggestionTotals(
        kcal: _num(json['kcal']),
        protein: _num(json['protein']),
        carbs: _num(json['carbs']),
        fat: _num(json['fat']),
      );

  final double kcal;
  final double protein;
  final double carbs;
  final double fat;
}

class SuggestedMealItem {
  const SuggestedMealItem({
    required this.foodId,
    required this.foodName,
    this.imageUrl,
    required this.servings,
    required this.kcal,
    required this.protein,
    required this.carbs,
    required this.fat,
  });

  factory SuggestedMealItem.fromJson(Map<String, dynamic> json) =>
      SuggestedMealItem(
        foodId: json['foodId'] as String,
        foodName: json['foodName'] as String,
        imageUrl: json['imageUrl'] as String?,
        servings: _num(json['servings']),
        kcal: _num(json['kcal']),
        protein: _num(json['protein']),
        carbs: _num(json['carbs']),
        fat: _num(json['fat']),
      );

  final String foodId;
  final String foodName;
  final String? imageUrl;
  final double servings;
  final double kcal;
  final double protein;
  final double carbs;
  final double fat;
}

class SuggestedMeal {
  const SuggestedMeal({required this.mealType, required this.items});

  factory SuggestedMeal.fromJson(Map<String, dynamic> json) => SuggestedMeal(
    mealType: json['mealType'] as String,
    items: [
      for (final i in (json['items'] as List))
        SuggestedMealItem.fromJson(i as Map<String, dynamic>),
    ],
  );

  /// BREAKFAST | LUNCH | DINNER | SNACK
  final String mealType;
  final List<SuggestedMealItem> items;

  double get kcal => items.fold(0, (s, i) => s + i.kcal);
}

class MealSuggestion {
  const MealSuggestion({
    required this.id,
    required this.date,
    this.rationale,
    required this.meals,
    required this.totals,
    this.target,
    required this.applied,
    required this.suggestionsLeft,
  });

  factory MealSuggestion.fromJson(Map<String, dynamic> json) => MealSuggestion(
    id: json['id'] as String,
    date: parseIsoDate(json['date'] as String),
    rationale: json['rationale'] as String?,
    meals: [
      for (final m in (json['meals'] as List))
        SuggestedMeal.fromJson(m as Map<String, dynamic>),
    ],
    totals: SuggestionTotals.fromJson(json['totals'] as Map<String, dynamic>),
    target: json['target'] == null
        ? null
        : SuggestionTotals.fromJson(json['target'] as Map<String, dynamic>),
    applied: json['applied'] as bool? ?? false,
    suggestionsLeft: (json['suggestionsLeft'] as num?)?.toInt() ?? 0,
  );

  final String id;
  final DateTime date;
  final String? rationale;
  final List<SuggestedMeal> meals;
  final SuggestionTotals totals;
  final SuggestionTotals? target;
  final bool applied;
  final int suggestionsLeft;
}
