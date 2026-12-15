import '../../../core/format/date_format.dart';
import '../../health/data/health_models.dart';

/// `GET /progress/summary` (docs/52 D4).
class ProgressSummary {
  const ProgressSummary({
    required this.currentStreakDays,
    required this.longestStreakDays,
    required this.last7Days,
    required this.weekTotals,
  });

  factory ProgressSummary.fromJson(Map<String, dynamic> json) {
    final streak = json['streak'] as Map<String, dynamic>? ?? const {};
    return ProgressSummary(
      currentStreakDays: (streak['currentDays'] as num?)?.toInt() ?? 0,
      longestStreakDays: (streak['longestDays'] as num?)?.toInt() ?? 0,
      last7Days: [
        for (final d in (json['last7Days'] as List? ?? const []))
          DayVolume.fromJson(d as Map<String, dynamic>),
      ],
      weekTotals: WeekTotals.fromJson(
        json['weekTotals'] as Map<String, dynamic>? ?? const {},
      ),
    );
  }

  final int currentStreakDays;
  final int longestStreakDays;
  final List<DayVolume> last7Days;
  final WeekTotals weekTotals;
}

class DayVolume {
  const DayVolume({
    required this.date,
    required this.volumeKg,
    required this.durationMinutes,
    required this.workouts,
    required this.isToday,
  });

  factory DayVolume.fromJson(Map<String, dynamic> json) => DayVolume(
    date: parseIsoDate(json['date'] as String),
    volumeKg: numOrNull(json['volumeKg']) ?? 0,
    durationMinutes: (json['durationMinutes'] as num?)?.toInt() ?? 0,
    workouts: (json['workouts'] as num?)?.toInt() ?? 0,
    isToday: json['isToday'] as bool? ?? false,
  );

  final DateTime date;
  final double volumeKg;
  final int durationMinutes;
  final int workouts;
  final bool isToday;
}

class WeekTotals {
  const WeekTotals({
    required this.volumeKg,
    required this.durationMinutes,
    required this.workouts,
  });

  factory WeekTotals.fromJson(Map<String, dynamic> json) => WeekTotals(
    volumeKg: numOrNull(json['volumeKg']) ?? 0,
    durationMinutes: (json['durationMinutes'] as num?)?.toInt() ?? 0,
    workouts: (json['workouts'] as num?)?.toInt() ?? 0,
  );

  final double volumeKg;
  final int durationMinutes;
  final int workouts;
}
