import '../../../core/format/date_format.dart';
import '../../health/data/health_models.dart';

/// Mã `missingData` (docs/52 D6).
abstract final class MissingData {
  static const healthProfile = 'HEALTH_PROFILE';
  static const mealPlan = 'MEAL_PLAN';
  static const workoutSchedule = 'WORKOUT_SCHEDULE';
}

/// Bộ chất dinh dưỡng trong khối `nutrition` (target/consumed/remaining). Tên trường như
/// `nutritionTarget` của §3: `caloriesKcal`, `proteinG`, `carbsG`, `fatG` (nhận thêm `kcal`).
class DashboardMacros {
  const DashboardMacros({
    required this.caloriesKcal,
    required this.proteinG,
    required this.carbsG,
    required this.fatG,
  });

  static DashboardMacros? tryFromJson(Object? json) {
    if (json is! Map<String, dynamic> || json.isEmpty) return null;
    return DashboardMacros(
      caloriesKcal: numOrNull(json['caloriesKcal'] ?? json['kcal']) ?? 0,
      proteinG: numOrNull(json['proteinG']) ?? 0,
      carbsG: numOrNull(json['carbsG']) ?? 0,
      fatG: numOrNull(json['fatG']) ?? 0,
    );
  }

  final double caloriesKcal;
  final double proteinG;
  final double carbsG;
  final double fatG;
}

class DashboardNutrition {
  const DashboardNutrition({
    this.target,
    this.consumed,
    this.remaining,
    this.hasMealPlan = false,
  });

  factory DashboardNutrition.fromJson(Map<String, dynamic>? json) =>
      DashboardNutrition(
        target: DashboardMacros.tryFromJson(json?['target']),
        consumed: DashboardMacros.tryFromJson(json?['consumed']),
        remaining: DashboardMacros.tryFromJson(json?['remaining']),
        hasMealPlan: json?['hasMealPlan'] as bool? ?? false,
      );

  final DashboardMacros? target;
  final DashboardMacros? consumed;
  final DashboardMacros? remaining;
  final bool hasMealPlan;
}

/// Một buổi tập trong `workout.today` / `workout.next`. Backend chưa chốt trường, nên đọc
/// mềm: tên = `title`/`name`/`programName`.
class DashboardWorkoutItem {
  const DashboardWorkoutItem({
    required this.title,
    this.date,
    this.startTime,
    this.status,
  });

  factory DashboardWorkoutItem.fromJson(Map<String, dynamic> json) {
    final date = (json['scheduledDate'] ?? json['date']) as String?;
    return DashboardWorkoutItem(
      title:
          (json['title'] ?? json['name'] ?? json['programName'] ?? 'Buổi tập')
              as String,
      date: date == null ? null : parseIsoDate(date.substring(0, 10)),
      startTime: json['startTime'] as String?,
      status: json['status'] as String?,
    );
  }

  final String title;
  final DateTime? date;
  final String? startTime;
  final String? status;
}

class DashboardCompletion {
  const DashboardCompletion({
    this.scheduledEligible = 0,
    this.completedEligible = 0,
    this.rate,
  });

  factory DashboardCompletion.fromJson(Map<String, dynamic>? json) =>
      DashboardCompletion(
        scheduledEligible: (json?['scheduledEligible'] as num?)?.toInt() ?? 0,
        completedEligible: (json?['completedEligible'] as num?)?.toInt() ?? 0,
        rate: numOrNull(json?['rate']),
      );

  final int scheduledEligible;
  final int completedEligible;

  /// null khi mẫu số = 0: hiển thị "—", không đổi thành 0%.
  final double? rate;
}

class DashboardWorkout {
  const DashboardWorkout({
    this.today = const [],
    this.next,
    this.completion = const DashboardCompletion(),
  });

  factory DashboardWorkout.fromJson(Map<String, dynamic>? json) {
    final next = json?['next'];
    return DashboardWorkout(
      today: [
        for (final e in (json?['today'] as List? ?? const []))
          DashboardWorkoutItem.fromJson(e as Map<String, dynamic>),
      ],
      next: next is Map<String, dynamic>
          ? DashboardWorkoutItem.fromJson(next)
          : null,
      completion: DashboardCompletion.fromJson(
        json?['completion'] as Map<String, dynamic>?,
      ),
    );
  }

  final List<DashboardWorkoutItem> today;
  final DashboardWorkoutItem? next;
  final DashboardCompletion completion;
}

class DashboardBody {
  const DashboardBody({this.currentWeightKg, this.bmi, this.trend});

  factory DashboardBody.fromJson(Map<String, dynamic>? json) => DashboardBody(
    currentWeightKg: numOrNull(json?['currentWeightKg']),
    bmi: numOrNull(json?['bmi']),
    trend: json?['trend'] as String?,
  );

  final double? currentWeightKg;
  final double? bmi;

  /// UP | DOWN | FLAT hoặc null.
  final String? trend;
}

/// `GET /dashboard` (API_specs.md dòng 927–968). Mọi giá trị là kết quả của backend.
class Dashboard {
  const Dashboard({
    required this.date,
    required this.nutrition,
    required this.workout,
    required this.body,
    required this.missingData,
  });

  factory Dashboard.fromJson(Map<String, dynamic> json) => Dashboard(
    date: parseIsoDate(json['date'] as String),
    nutrition: DashboardNutrition.fromJson(
      json['nutrition'] as Map<String, dynamic>?,
    ),
    workout: DashboardWorkout.fromJson(
      json['workout'] as Map<String, dynamic>?,
    ),
    body: DashboardBody.fromJson(json['body'] as Map<String, dynamic>?),
    missingData: [
      for (final m in (json['missingData'] as List? ?? const [])) m as String,
    ],
  );

  final DateTime date;
  final DashboardNutrition nutrition;
  final DashboardWorkout workout;
  final DashboardBody body;
  final List<String> missingData;

  bool missing(String code) => missingData.contains(code);
}
