import '../../../../core/format/date_format.dart';
import '../../log/data/log_models.dart';

/// Kỷ lục hiện tại của user cho một (bài, loại). docs/42 §3 F4.
class WorkoutRecord {
  const WorkoutRecord({
    required this.exerciseId,
    required this.exerciseName,
    required this.type,
    required this.value,
    required this.achievedOn,
    required this.workoutLogId,
  });

  /// null nếu loại kỷ lục lạ (backend thêm loại mới) để app cũ không vỡ.
  static WorkoutRecord? tryFromJson(Map<String, dynamic> json) {
    final type = RecordType.tryParse(json['type']);
    if (type == null) return null;
    return WorkoutRecord(
      exerciseId: json['exerciseId'] as String,
      exerciseName: json['exerciseName'] as String,
      type: type,
      value: (json['value'] as num).toDouble(),
      achievedOn: parseIsoDate(json['achievedOn'] as String),
      workoutLogId: json['workoutLogId'] as String,
    );
  }

  final String exerciseId;
  final String exerciseName;
  final RecordType type;
  final double value;
  final DateTime achievedOn;
  final String workoutLogId;
}

/// Hợp đồng là mảng trần; vẫn nhận object bọc (`items`/`records`/`content`) nếu backend đổi.
List<WorkoutRecord> parseWorkoutRecords(Object? body) {
  final list = switch (body) {
    final List<dynamic> l => l,
    final Map<String, dynamic> m =>
      (m['items'] ?? m['records'] ?? m['content'] ?? const []) as List,
    _ => const [],
  };
  return [
    for (final r in list) ?WorkoutRecord.tryFromJson(r as Map<String, dynamic>),
  ];
}

/// Một buổi tập = một điểm trên biểu đồ.
class ProgressPoint {
  const ProgressPoint({
    required this.workoutDate,
    required this.workoutLogId,
    required this.maxWeightKg,
    this.est1RmKg,
    required this.volumeKg,
    required this.totalReps,
    required this.setCount,
  });

  factory ProgressPoint.fromJson(Map<String, dynamic> json) => ProgressPoint(
    workoutDate: parseIsoDate(json['workoutDate'] as String),
    workoutLogId: json['workoutLogId'] as String,
    maxWeightKg: (json['maxWeightKg'] as num).toDouble(),
    est1RmKg: (json['est1RmKg'] as num?)?.toDouble(),
    volumeKg: (json['volumeKg'] as num).toDouble(),
    totalReps: (json['totalReps'] as num).toInt(),
    setCount: (json['setCount'] as num).toInt(),
  );

  final DateTime workoutDate;
  final String workoutLogId;
  final double maxWeightKg;

  /// null nếu buổi đó không có hiệp ≤ 12 lần có tạ.
  final double? est1RmKg;
  final double volumeKg;
  final int totalReps;
  final int setCount;
}

class ExerciseProgress {
  const ExerciseProgress({
    required this.exerciseId,
    required this.exerciseName,
    required this.weighted,
    required this.points,
  });

  factory ExerciseProgress.fromJson(Map<String, dynamic> json) =>
      ExerciseProgress(
        exerciseId: json['exerciseId'] as String,
        exerciseName: json['exerciseName'] as String,
        weighted: json['weighted'] as bool? ?? false,
        points: [
          for (final p in (json['points'] as List? ?? const []))
            ProgressPoint.fromJson(p as Map<String, dynamic>),
        ],
      );

  final String exerciseId;
  final String exerciseName;

  /// Có hiệp nào có tạ trong khoảng; false → bài không tạ, chỉ có chỉ số "Số lần".
  final bool weighted;
  final List<ProgressPoint> points;
}

/// Chỉ số vẽ trên biểu đồ (docs/42 §5).
enum ProgressMetric {
  maxWeight('Tạ cao nhất', 'kg'),
  est1Rm('1RM ước tính', 'kg'),
  volume('Volume', 'kg'),
  reps('Số lần', 'lần');

  const ProgressMetric(this.label, this.unit);
  final String label;
  final String unit;

  /// null = buổi này không có giá trị cho chỉ số (không vẽ điểm, không nội suy).
  double? valueOf(ProgressPoint p) => switch (this) {
    maxWeight => p.maxWeightKg,
    est1Rm => p.est1RmKg,
    volume => p.volumeKg,
    reps => p.totalReps.toDouble(),
  };
}
