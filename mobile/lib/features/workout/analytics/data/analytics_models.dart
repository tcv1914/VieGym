import '../../../../core/format/date_format.dart';

/// Khoảng thời gian của MH28 (docs/53 D7).
enum AnalyticsRange {
  week('WEEK', 'Tuần này'),
  month('MONTH', 'Tháng này'),
  quarter('QUARTER', '3 tháng');

  const AnalyticsRange(this.code, this.label);
  final String code;
  final String label;
}

class AnalyticsTotals {
  const AnalyticsTotals({
    required this.volumeKg,
    required this.workouts,
    required this.durationMinutes,
    required this.completedSets,
  });

  factory AnalyticsTotals.fromJson(Map<String, dynamic> j) => AnalyticsTotals(
    volumeKg: (j['volumeKg'] as num?)?.toDouble() ?? 0,
    workouts: (j['workouts'] as num?)?.toInt() ?? 0,
    durationMinutes: (j['durationMinutes'] as num?)?.toInt() ?? 0,
    completedSets: (j['completedSets'] as num?)?.toInt() ?? 0,
  );

  final double volumeKg;
  final int workouts;
  final int durationMinutes;
  final int completedSets;
}

/// Nhóm vận động Đẩy/Kéo/Chân/Khác.
enum SplitGroup {
  push('PUSH', 'Đẩy'),
  pull('PULL', 'Kéo'),
  legs('LEGS', 'Chân'),
  other('OTHER', 'Khác');

  const SplitGroup(this.code, this.label);
  final String code;
  final String label;
}

class SplitShare {
  const SplitShare({required this.volumeKg, required this.pct});

  factory SplitShare.fromJson(Object? j) {
    final m = j is Map<String, dynamic> ? j : const <String, dynamic>{};
    return SplitShare(
      volumeKg: (m['volumeKg'] as num?)?.toDouble() ?? 0,
      pct: (m['pct'] as num?)?.toDouble() ?? 0,
    );
  }

  final double volumeKg;
  final double pct;
}

class VolumePoint {
  const VolumePoint({required this.date, required this.volumeKg});

  /// Hỗ trợ cả `date` (ngày) lẫn `weekStart` (tuần) như D7.
  factory VolumePoint.fromJson(Map<String, dynamic> j) => VolumePoint(
    date: parseIsoDate((j['date'] ?? j['weekStart']) as String),
    volumeKg: (j['volumeKg'] as num?)?.toDouble() ?? 0,
  );

  final DateTime date;
  final double volumeKg;
}

class AnalyticsCompletion {
  const AnalyticsCompletion({
    required this.completed,
    required this.eligible,
    required this.rate,
  });

  factory AnalyticsCompletion.fromJson(Object? j) {
    final m = j is Map<String, dynamic> ? j : const <String, dynamic>{};
    return AnalyticsCompletion(
      completed: (m['completed'] as num?)?.toInt() ?? 0,
      eligible: (m['eligible'] as num?)?.toInt() ?? 0,
      rate: (m['rate'] as num?)?.toDouble() ?? 0,
    );
  }

  final int completed;
  final int eligible;

  /// 0..1 (backend; null khi eligible = 0 → 0); [percent] là 0..100.
  final double rate;

  double get percent => rate * 100;
}

class Analytics {
  const Analytics({
    required this.range,
    required this.from,
    required this.to,
    required this.totals,
    required this.previousVolumeKg,
    required this.progressiveOverloadPct,
    required this.split,
    required this.volumeSeries,
    required this.completion,
  });

  factory Analytics.fromJson(Map<String, dynamic> j) {
    final split = j['split'] as Map<String, dynamic>? ?? const {};
    return Analytics(
      range: j['range'] as String? ?? '',
      from: j['from'] is String ? parseIsoDate(j['from'] as String) : null,
      to: j['to'] is String ? parseIsoDate(j['to'] as String) : null,
      totals: AnalyticsTotals.fromJson(
        j['totals'] as Map<String, dynamic>? ?? const {},
      ),
      previousVolumeKg:
          ((j['previous'] as Map<String, dynamic>?)?['volumeKg'] as num?)
              ?.toDouble() ??
          0,
      progressiveOverloadPct: (j['progressiveOverloadPct'] as num?)?.toDouble(),
      split: {
        for (final g in SplitGroup.values) g: SplitShare.fromJson(split[g.code]),
      },
      volumeSeries: [
        for (final p in (j['volumeSeries'] as List? ?? const []))
          VolumePoint.fromJson(p as Map<String, dynamic>),
      ],
      completion: AnalyticsCompletion.fromJson(j['completion']),
    );
  }

  final String range;
  final DateTime? from;
  final DateTime? to;
  final AnalyticsTotals totals;
  final double previousVolumeKg;

  /// null = kỳ trước không có volume → hiển thị "—".
  final double? progressiveOverloadPct;
  final Map<SplitGroup, SplitShare> split;
  final List<VolumePoint> volumeSeries;
  final AnalyticsCompletion completion;
}

enum RecoveryStatus {
  recovering('RECOVERING', 'Đang hồi phục'),
  partial('PARTIAL', 'Gần hồi phục'),
  ready('READY', 'Sẵn sàng');

  const RecoveryStatus(this.code, this.label);
  final String code;
  final String label;

  static RecoveryStatus parse(Object? code) {
    for (final s in values) {
      if (s.code == code) return s;
    }
    return ready;
  }
}

class MuscleRecovery {
  const MuscleRecovery({
    required this.muscleGroupId,
    required this.name,
    required this.lastTrainedAt,
    required this.hoursSince,
    required this.recoveryHours,
    required this.recoveryPct,
    required this.status,
  });

  factory MuscleRecovery.fromJson(Map<String, dynamic> j) => MuscleRecovery(
    muscleGroupId: j['muscleGroupId'].toString(),
    name: j['name'] as String? ?? '',
    lastTrainedAt: j['lastTrainedAt'] is String
        ? DateTime.parse(j['lastTrainedAt'] as String).toLocal()
        : null,
    hoursSince: (j['hoursSince'] as num?)?.toDouble() ?? 0,
    recoveryHours: (j['recoveryHours'] as num?)?.toInt() ?? 48,
    recoveryPct: (j['recoveryPct'] as num?)?.toDouble() ?? 100,
    status: RecoveryStatus.parse(j['status']),
  );

  final String muscleGroupId;
  final String name;
  final DateTime? lastTrainedAt;
  final double hoursSince;
  final int recoveryHours;
  final double recoveryPct;
  final RecoveryStatus status;
}

List<MuscleRecovery> parseRecovery(Object? body) {
  final list = switch (body) {
    final List<dynamic> l => l,
    final Map<String, dynamic> m =>
      (m['items'] ?? m['muscleGroups'] ?? const []) as List,
    _ => const [],
  };
  return [for (final r in list) MuscleRecovery.fromJson(r as Map<String, dynamic>)];
}
