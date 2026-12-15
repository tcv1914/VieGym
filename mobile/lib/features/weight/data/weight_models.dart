import '../../../core/format/date_format.dart';
import '../../health/data/health_models.dart';

/// Một lần cân (API_specs §3). [logDate] là ngày lịch (UTC 0h, xem `dateOnly`); khóa tự nhiên
/// theo (user, ngày) nên không có id riêng.
class WeightLog {
  const WeightLog({required this.logDate, required this.weightKg, this.note});

  /// Nhận `loggedDate` (bản ghi) hoặc `date` (điểm trong trend).
  factory WeightLog.fromJson(Map<String, dynamic> json) => WeightLog(
    logDate: parseIsoDate((json['loggedDate'] ?? json['date']) as String),
    weightKg: (json['weightKg'] as num).toDouble(),
    note: json['note'] as String?,
  );

  final DateTime logDate;
  final double weightKg;
  final String? note;
}

/// `GET /weight-logs/trend`. [sufficientData]=false (dưới 2 điểm) → không có [changeKg]/[direction].
class WeightTrend {
  const WeightTrend({
    required this.days,
    required this.from,
    required this.to,
    required this.sufficientData,
    required this.points,
    this.startWeightKg,
    this.currentWeightKg,
    this.changeKg,
    this.direction,
  });

  factory WeightTrend.fromJson(Map<String, dynamic> json) => WeightTrend(
    days: json['days'] as int,
    from: parseIsoDate(json['from'] as String),
    to: parseIsoDate(json['to'] as String),
    startWeightKg: numOrNull(json['startWeightKg']),
    currentWeightKg: numOrNull(json['currentWeightKg']),
    changeKg: numOrNull(json['changeKg']),
    direction: json['direction'] as String?,
    sufficientData: json['sufficientData'] as bool? ?? false,
    points: [
      for (final p in (json['points'] as List? ?? const []))
        WeightLog.fromJson(p as Map<String, dynamic>),
    ],
  );

  final int days;
  final DateTime from;
  final DateTime to;
  final double? startWeightKg;
  final double? currentWeightKg;
  final double? changeKg;

  /// UP | DOWN | FLAT (hoặc null khi chưa đủ dữ liệu).
  final String? direction;
  final bool sufficientData;
  final List<WeightLog> points;
}

/// Kết quả `PUT /weight-logs/{date}`.
class WeightUpdateResult {
  const WeightUpdateResult({
    required this.weightLog,
    required this.metricsUpdated,
    this.metrics,
  });

  factory WeightUpdateResult.fromJson(Map<String, dynamic> json) {
    final metrics = json['metrics'];
    return WeightUpdateResult(
      weightLog: WeightLog.fromJson(json['weightLog'] as Map<String, dynamic>),
      metricsUpdated: json['metricsUpdated'] as bool? ?? false,
      metrics: metrics is Map<String, dynamic>
          ? HealthMetrics.fromJson(metrics)
          : null,
    );
  }

  final WeightLog weightLog;
  final bool metricsUpdated;
  final HealthMetrics? metrics;
}
