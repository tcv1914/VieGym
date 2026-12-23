import '../../../../core/format/date_format.dart';
import '../../log/presentation/log_format.dart' show kgText;

/// Loại kỷ lục cá nhân theo API_specs `/personal-records` (docs/53 D6).
enum PrType {
  maxWeight('MAX_WEIGHT', 'Tạ cao nhất', 'kg'),
  maxReps('MAX_REPS', 'Nhiều lần nhất', 'lần'),
  maxVolume('MAX_VOLUME', 'Khối lượng một hiệp', 'kg');

  const PrType(this.code, this.label, this.unit);
  final String code;
  final String label;
  final String unit;

  /// Mã lạ → null để bỏ qua thay vì làm hỏng cả màn.
  static PrType? tryParse(Object? code) {
    for (final t in values) {
      if (t.code == code) return t;
    }
    return null;
  }
}

/// "62,5 kg" / "12 lần".
String prValueText(PrType type, double value) =>
    '${kgText(value)} ${type.unit}';

/// Kỷ lục hiện tại của user cho một (bài, loại). docs/53 D6.
class WorkoutRecord {
  const WorkoutRecord({
    required this.exerciseId,
    required this.exerciseName,
    required this.type,
    required this.value,
    required this.achievedOn,
    this.previousValue,
    this.workoutLogId,
  });

  /// null nếu loại kỷ lục lạ (backend thêm loại mới) để app cũ không vỡ.
  static WorkoutRecord? tryFromJson(Map<String, dynamic> json) {
    final type = PrType.tryParse(json['type']);
    if (type == null) return null;
    final at = (json['achievedAt'] ?? json['achievedOn']) as String;
    return WorkoutRecord(
      exerciseId: json['exerciseId'].toString(),
      exerciseName: _displayName(json),
      type: type,
      value: (json['value'] as num).toDouble(),
      previousValue: (json['previousValue'] as num?)?.toDouble(),
      achievedOn: at.length > 10
          ? DateTime.parse(at).toLocal()
          : parseIsoDate(at),
      workoutLogId: json['workoutLogId']?.toString(),
    );
  }

  /// Ưu tiên tên tiếng Việt (`nameVi`), giống màn giáo án; trống thì dùng tên gốc.
  static String _displayName(Map<String, dynamic> json) {
    final vi = (json['nameVi'] as String?)?.trim();
    if (vi != null && vi.isNotEmpty) return vi;
    return (json['exerciseName'] as String?) ?? '';
  }

  final String exerciseId;
  final String exerciseName;
  final PrType type;
  final double value;

  /// null = lần đầu tập bài này.
  final double? previousValue;

  /// Thời điểm lập kỷ lục (`achievedAt`).
  final DateTime achievedOn;
  final String? workoutLogId;
}

/// Hợp đồng có thể là mảng trần hoặc object bọc (`items`/`records`/`content`).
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
  volume('Khối lượng', 'kg'),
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
