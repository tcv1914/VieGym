import '../../../../core/format/date_format.dart';

int _count(Object? v) => (v as num?)?.toInt() ?? 0;

/// Chuỗi ngày tập (docs/43 BR-W16). Cùng shape trong lịch tháng và `training.streak` của dashboard.
class Streak {
  const Streak({
    required this.current,
    required this.longest,
    this.lastWorkoutDate,
    required this.activeToday,
  });

  factory Streak.fromJson(Map<String, dynamic> json) => Streak(
    current: _count(json['current']),
    longest: _count(json['longest']),
    lastWorkoutDate: json['lastWorkoutDate'] == null
        ? null
        : parseIsoDate(json['lastWorkoutDate'] as String),
    activeToday: json['activeToday'] as bool? ?? false,
  );

  /// null khi backend cũ chưa có trường (hoặc dữ liệu không phải object).
  static Streak? tryFromJson(Object? json) {
    if (json is! Map<String, dynamic>) return null;
    try {
      return Streak.fromJson(json);
    } catch (_) {
      return null;
    }
  }

  final int current;
  final int longest;
  final DateTime? lastWorkoutDate;
  final bool activeToday;
}

/// Số đếm của một ngày; ngày không có gì không nằm trong `days`.
class CalendarDay {
  const CalendarDay({
    required this.date,
    this.logCount = 0,
    this.freeLogCount = 0,
    this.scheduledCount = 0,
    this.completedCount = 0,
    this.cancelledCount = 0,
    this.missedCount = 0,
  });

  factory CalendarDay.fromJson(Map<String, dynamic> json) => CalendarDay(
    date: parseIsoDate(json['date'] as String),
    logCount: _count(json['logCount']),
    freeLogCount: _count(json['freeLogCount']),
    scheduledCount: _count(json['plannedCount'] ?? json['scheduledCount']),
    completedCount: _count(json['completedCount']),
    cancelledCount: _count(json['cancelledCount']),
    missedCount: _count(json['missedCount']),
  );

  final DateTime date;
  final int logCount;
  final int freeLogCount;
  final int scheduledCount;
  final int completedCount;
  final int cancelledCount;

  /// Lịch quá hạn chưa tập (MISSED).
  final int missedCount;
}

class CalendarSummary {
  const CalendarSummary({
    required this.workoutDays,
    required this.logCount,
    this.freeLogCount = 0,
    this.scheduledCount = 0,
    this.completedCount = 0,
    this.cancelledCount = 0,
    this.missedCount = 0,
  });

  factory CalendarSummary.fromJson(Map<String, dynamic> json) =>
      CalendarSummary(
        workoutDays: _count(json['workoutDays']),
        logCount: _count(json['logCount']),
        freeLogCount: _count(json['freeLogCount']),
        scheduledCount: _count(json['plannedCount'] ?? json['scheduledCount']),
        completedCount: _count(json['completedCount']),
        cancelledCount: _count(json['cancelledCount']),
        missedCount: _count(json['missedCount']),
      );

  final int workoutDays;
  final int logCount;
  final int freeLogCount;
  final int scheduledCount;
  final int completedCount;
  final int cancelledCount;
  final int missedCount;
}

/// GET /api/v1/workout-calendar?month=YYYY-MM (docs/43 §3).
class WorkoutCalendar {
  const WorkoutCalendar({
    required this.month,
    required this.from,
    required this.to,
    required this.today,
    required this.days,
    required this.summary,
    required this.streak,
  });

  factory WorkoutCalendar.fromJson(Map<String, dynamic> json) =>
      WorkoutCalendar(
        month: json['month'] as String,
        from: parseIsoDate(json['from'] as String),
        to: parseIsoDate(json['to'] as String),
        today: parseIsoDate(json['today'] as String),
        days: [
          for (final d in json['days'] as List)
            CalendarDay.fromJson(d as Map<String, dynamic>),
        ],
        summary: CalendarSummary.fromJson(
          json['summary'] as Map<String, dynamic>,
        ),
        streak: Streak.fromJson(json['streak'] as Map<String, dynamic>),
      );

  final String month;
  final DateTime from;
  final DateTime to;

  /// Hôm nay theo múi giờ user (server).
  final DateTime today;
  final List<CalendarDay> days;
  final CalendarSummary summary;
  final Streak streak;

  CalendarDay? on(DateTime day) {
    final d = dateOnly(day);
    for (final x in days) {
      if (x.date == d) return x;
    }
    return null;
  }
}
