import '../../../../core/format/date_format.dart';

/// Buổi tập đã hoàn thành (docs/53 §3). Chỉ đọc: buổi được tạo bởi finish session,
/// không còn ghi tay (D10). Số liệu là dữ liệu thực tế đã lưu.
class LogSet {
  const LogSet({
    required this.setNumber,
    this.reps,
    this.weightKg,
    this.durationSeconds,
    this.rpe,
    this.completed = true,
  });

  factory LogSet.fromJson(Map<String, dynamic> json) => LogSet(
    setNumber: json['setNumber'] as int,
    reps: (json['reps'] as num?)?.toInt(),
    weightKg: (json['weightKg'] as num?)?.toDouble(),
    durationSeconds: (json['durationSeconds'] as num?)?.toInt(),
    rpe: (json['rpe'] as num?)?.toDouble(),
    completed: json['completed'] as bool? ?? true,
  );

  final int setNumber;
  final int? reps;

  /// Tạ ngoài; 0/null = không dùng tạ.
  final double? weightKg;
  final int? durationSeconds;
  final double? rpe;

  /// false: hiệp có lưu nhưng không tính volume/PR (D5).
  final bool completed;
}

class LogExercise {
  const LogExercise({
    required this.exerciseId,
    required this.name,
    required this.sortOrder,
    this.exerciseVolumeKg = 0,
    this.completed = true,
    required this.sets,
    this.thumbnailUrl,
  });

  factory LogExercise.fromJson(Map<String, dynamic> json) => LogExercise(
    exerciseId: json['exerciseId'] as String,
    name: json['name'] as String,
    sortOrder: json['sortOrder'] as int,
    exerciseVolumeKg: (json['exerciseVolumeKg'] as num?)?.toDouble() ?? 0,
    completed: json['completed'] as bool? ?? true,
    sets: ((json['sets'] as List?) ?? const [])
        .map((e) => LogSet.fromJson(e as Map<String, dynamic>))
        .toList(),
    thumbnailUrl: json['thumbnailUrl'] as String?,
  );

  final String exerciseId;
  final String? thumbnailUrl;

  /// Tên lúc ghi; không đổi khi bài trong thư viện đổi tên hay bị ẩn.
  final String name;
  final int sortOrder;
  final double exerciseVolumeKg;
  final bool completed;
  final List<LogSet> sets;
}

/// Một dòng của `GET /workout-logs`.
class LogSummary {
  const LogSummary({
    required this.id,
    required this.title,
    required this.completedAt,
    this.serverWorkoutDate,
    this.durationSeconds = 0,
    this.totalVolumeKg = 0,
    this.completedSets = 0,
    this.plannedSets = 0,
    this.prCount = 0,
  });

  factory LogSummary.fromJson(Map<String, dynamic> json) => LogSummary(
    id: (json['id'] ?? json['workoutLogId']) as String,
    title: json['title'] as String,
    completedAt: DateTime.parse(json['completedAt'] as String).toLocal(),
    serverWorkoutDate: json['workoutDate'] is String
        ? parseIsoDate(json['workoutDate'] as String)
        : null,
    durationSeconds: (json['durationSeconds'] as num?)?.toInt() ?? 0,
    totalVolumeKg: (json['totalVolumeKg'] as num?)?.toDouble() ?? 0,
    completedSets: (json['completedSets'] as num?)?.toInt() ?? 0,
    plannedSets: (json['plannedSets'] as num?)?.toInt() ?? 0,
    prCount: (json['prCount'] as num?)?.toInt() ?? 0,
  );

  final String id;
  final String title;
  final DateTime completedAt;
  final int durationSeconds;
  final double totalVolumeKg;
  final int completedSets;
  final int plannedSets;
  final int prCount;

  /// Ngày tập do server tính (`workoutDate`, múi giờ user); thiếu thì suy từ giờ máy.
  final DateTime? serverWorkoutDate;

  DateTime get workoutDate =>
      serverWorkoutDate ??
      DateTime.utc(completedAt.year, completedAt.month, completedAt.day);

  int get durationMinutes => (durationSeconds / 60).round();
}

/// Loại kỷ lục cá nhân (D6).
enum RecordType {
  maxWeight('MAX_WEIGHT'),
  est1Rm('EST_1RM'),
  maxReps('MAX_REPS'),
  maxVolume('MAX_VOLUME');

  const RecordType(this.code);
  final String code;

  /// Mã lạ (backend thêm loại mới) → null để bỏ qua thay vì làm hỏng cả màn.
  static RecordType? tryParse(Object? code) {
    for (final t in values) {
      if (t.code == code) return t;
    }
    return null;
  }

  String get label => switch (this) {
    maxWeight => 'Tạ cao nhất',
    est1Rm => '1RM ước tính',
    maxReps => 'Nhiều lần nhất',
    maxVolume => 'Khối lượng 1 hiệp',
  };

  String get unit => this == maxReps ? 'lần' : 'kg';
}

/// Kỷ lục lập được trong một buổi. `previousValue == null` là lần đầu tập bài đó:
/// không hiện huy hiệu "PR mới" (D6).
class LogRecord {
  const LogRecord({
    required this.exerciseId,
    required this.exerciseName,
    required this.type,
    required this.value,
    this.previousValue,
    this.isNew = true,
  });

  static LogRecord? tryFromJson(Map<String, dynamic> json) {
    final type = RecordType.tryParse(json['type']);
    if (type == null) return null;
    return LogRecord(
      exerciseId: json['exerciseId'] as String,
      exerciseName: json['exerciseName'] as String,
      type: type,
      value: (json['value'] as num).toDouble(),
      previousValue: (json['previousValue'] as num?)?.toDouble(),
      isNew: json['isNew'] as bool? ?? true,
    );
  }

  final String exerciseId;
  final String exerciseName;
  final RecordType type;
  final double value;
  final double? previousValue;
  final bool isNew;

  /// Huy hiệu chỉ khi vượt mức cũ thật sự.
  bool get showBadge => isNew && previousValue != null;
}

/// Chi tiết buổi tập: kết quả finish (201) và `GET /workout-logs/{id}`.
class LogDetail {
  const LogDetail({
    required this.id,
    required this.title,
    this.startedAt,
    required this.completedAt,
    this.durationSeconds = 0,
    this.totalVolumeKg = 0,
    this.estimatedCaloriesKcal,
    this.completedSets = 0,
    this.plannedSets = 0,
    this.note,
    this.exercises = const [],
    this.records = const [],
  });

  factory LogDetail.fromJson(Map<String, dynamic> json) => LogDetail(
    id: json['workoutLogId'] as String? ?? json['id'] as String,
    title: json['title'] as String,
    startedAt: json['startedAt'] == null
        ? null
        : DateTime.parse(json['startedAt'] as String).toLocal(),
    completedAt: DateTime.parse(json['completedAt'] as String).toLocal(),
    durationSeconds: (json['durationSeconds'] as num?)?.toInt() ?? 0,
    totalVolumeKg: (json['totalVolumeKg'] as num?)?.toDouble() ?? 0,
    estimatedCaloriesKcal: (json['estimatedCaloriesKcal'] as num?)?.toDouble(),
    completedSets: (json['completedSets'] as num?)?.toInt() ?? 0,
    plannedSets: (json['plannedSets'] as num?)?.toInt() ?? 0,
    note: json['note'] as String?,
    exercises: [
      for (final e in (json['exercises'] as List? ?? const []))
        LogExercise.fromJson(e as Map<String, dynamic>),
    ],
    records: [
      for (final r in (json['personalRecords'] as List? ?? const []))
        ?LogRecord.tryFromJson(r as Map<String, dynamic>),
    ],
  );

  final String id;
  final String title;
  final DateTime? startedAt;
  final DateTime completedAt;
  final int durationSeconds;
  final double totalVolumeKg;

  /// Ước tính theo MET (D5); null khi chưa có cân nặng.
  final double? estimatedCaloriesKcal;
  final int completedSets;
  final int plannedSets;
  final String? note;
  final List<LogExercise> exercises;
  final List<LogRecord> records;

  /// Kỷ lục thật sự mới (có mức cũ để so sánh).
  List<LogRecord> get badgeRecords =>
      records.where((r) => r.showBadge).toList();
}

class LogPage {
  const LogPage({
    required this.items,
    required this.page,
    required this.totalItems,
    required this.hasNext,
  });

  factory LogPage.fromJson(Map<String, dynamic> json) => LogPage(
    items: ((json['content'] ?? json['items']) as List)
        .map((e) => LogSummary.fromJson(e as Map<String, dynamic>))
        .toList(),
    page: json['page'] as int? ?? 0,
    totalItems: json['totalElements'] as int? ?? 0,
    hasNext: json['hasNext'] as bool? ?? false,
  );

  final List<LogSummary> items;
  final int page;
  final int totalItems;
  final bool hasNext;
}
