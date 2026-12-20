/// Giáo án theo API_specs §4 / docs/53 D2–D3. Thứ tự buổi/bài do server gán theo thứ tự mảng.
enum ProgramType {
  ppl('PPL', 'Push / Pull / Legs'),
  upperLower('UPPER_LOWER', 'Upper / Lower'),
  fullBody('FULL_BODY', 'Full Body'),
  custom('CUSTOM', 'Tùy chỉnh');

  const ProgramType(this.code, this.label);

  final String code;
  final String label;

  /// Mã lạ → CUSTOM thay vì làm hỏng cả màn.
  static ProgramType parse(Object? code) =>
      values.firstWhere((t) => t.code == code, orElse: () => custom);
}

class ProgramSummary {
  const ProgramSummary({
    required this.id,
    required this.name,
    this.description,
    required this.isTemplate,
    bool isActive = false,
    String? status,
    this.programType = ProgramType.custom,
    required this.dayCount,
  }) : status = status ?? (isActive ? 'ACTIVE' : 'INACTIVE');

  factory ProgramSummary.fromJson(Map<String, dynamic> json) => ProgramSummary(
    id: json['id'] as String,
    name: json['name'] as String,
    description: json['description'] as String?,
    isTemplate: json['isTemplate'] as bool? ?? false,
    isActive: json['isActive'] as bool? ?? false,
    status: json['status'] as String?,
    programType: ProgramType.parse(json['programType']),
    dayCount: (json['dayCount'] ?? (json['days'] as List?)?.length ?? 0) as int,
  );

  final String id;
  final String name;
  final String? description;
  final bool isTemplate;

  /// ACTIVE / INACTIVE / ARCHIVED.
  final String status;
  final ProgramType programType;
  final int dayCount;

  bool get isActive => status == 'ACTIVE';
}

class ProgramExercise {
  const ProgramExercise({
    required this.id,
    required this.orderNo,
    required this.exerciseId,
    required this.exerciseName,
    this.nameVi,
    required this.exerciseActive,
    this.thumbnailUrl,
    required this.targetSets,
    int? targetReps,
    int? targetRepsMin,
    this.targetRepsMax,
    this.targetDurationSeconds,
    required this.restSeconds,
    this.note,
    this.targetWeightKg,
    this.lastWeightKg,
    this.warning,
  }) : targetRepsMin = targetRepsMin ?? targetReps;

  /// [warning]: cảnh báo của bài này lấy từ `warnings[]` cấp giáo án (field
  /// `days[i].exercises[j].exerciseId`); mặc định đọc `warning` nếu có.
  factory ProgramExercise.fromJson(
    Map<String, dynamic> json, {
    String? warning,
  }) {
    return ProgramExercise(
      id: json['id'] as String,
      orderNo: (json['orderNo'] ?? json['sortOrder']) as int,
      exerciseId: json['exerciseId'] as String,
      exerciseName: (json['exerciseName'] ?? json['name']) as String,
      nameVi: json['nameVi'] as String?,
      exerciseActive:
          json['exerciseActive'] as bool? ??
          !(json['hidden'] as bool? ?? false),
      thumbnailUrl: json['thumbnailUrl'] as String?,
      targetSets: json['targetSets'] as int,
      targetRepsMin: (json['targetRepsMin'] ?? json['targetReps']) as int?,
      targetRepsMax: (json['targetRepsMax'] ?? json['targetReps']) as int?,
      targetDurationSeconds: json['targetDurationSeconds'] as int?,
      restSeconds: json['restSeconds'] as int,
      note: json['note'] as String?,
      targetWeightKg: (json['targetWeightKg'] as num?)?.toDouble(),
      lastWeightKg: (json['lastWeightKg'] as num?)?.toDouble(),
      warning: warning ?? json['warning'] as String?,
    );
  }

  final String id;
  final int orderNo;
  final String exerciseId;
  final String exerciseName;
  final String? nameVi;

  /// Tên hiển thị: ưu tiên tiếng Việt.
  String get displayName =>
      (nameVi == null || nameVi!.trim().isEmpty) ? exerciseName : nameVi!;

  /// false: bài đã bị ẩn khỏi thư viện (hidden), cần thay trước khi lưu hoặc xếp lịch.
  final bool exerciseActive;
  final String? thumbnailUrl;
  final int targetSets;
  final int? targetRepsMin;
  final int? targetRepsMax;

  /// Bài theo thời lượng (cardio/mobility): có giá trị thì không dùng reps.
  final int? targetDurationSeconds;
  final int restSeconds;
  final String? note;

  /// Mức tạ dự kiến (docs/47 B1): null = chưa đặt, 0 = không dùng tạ ngoài.
  final double? targetWeightKg;

  /// Tạ nặng nhất lần gần nhất đã ghi bài này; chỉ có trong chi tiết lịch.
  final double? lastWeightKg;

  /// Cảnh báo của server (bài bị ẩn). Gợi ý thay lấy từ `/exercises/{id}/alternatives`.
  final String? warning;

  /// Tương thích: số lần tối thiểu.
  int? get targetReps => targetRepsMin;

  bool get isDuration => targetDurationSeconds != null;
}

class ProgramDay {
  const ProgramDay({
    required this.id,
    required this.dayOrder,
    required this.name,
    this.note,
    required this.exercises,
  });

  /// [index]/[warnings]: vị trí buổi và `warnings[]` của server (field → message)
  /// để gắn cảnh báo vào từng bài.
  factory ProgramDay.fromJson(
    Map<String, dynamic> json, {
    int index = 0,
    Map<String, String> warnings = const {},
  }) => ProgramDay(
    id: json['id'] as String,
    dayOrder: (json['dayOrder'] ?? json['dayNumber']) as int,
    name: json['name'] as String,
    note: json['note'] as String?,
    exercises: [
      for (final (j, e) in (json['exercises'] as List).indexed)
        ProgramExercise.fromJson(
          e as Map<String, dynamic>,
          warning: warnings['days[$index].exercises[$j].exerciseId'],
        ),
    ],
  );

  final String id;
  final int dayOrder;
  final String name;
  final String? note;
  final List<ProgramExercise> exercises;

  bool get hasInactiveExercise => exercises.any((e) => !e.exerciseActive);
}

class ProgramDetail {
  const ProgramDetail({
    required this.id,
    required this.name,
    this.description,
    required this.isTemplate,
    bool isActive = false,
    String? status,
    this.programType = ProgramType.custom,
    this.sourceTemplateId,
    required this.version,
    required this.days,
  }) : status = status ?? (isActive ? 'ACTIVE' : 'INACTIVE');

  factory ProgramDetail.fromJson(Map<String, dynamic> json) {
    final warnings = <String, String>{
      for (final w in (json['warnings'] as List? ?? const []))
        if (w is Map && w['field'] != null)
          w['field'].toString(): (w['message'] ?? w['code'] ?? '').toString(),
    };
    return ProgramDetail(
      id: json['id'] as String,
      name: json['name'] as String,
      description: json['description'] as String?,
      isTemplate: json['isTemplate'] as bool? ?? false,
      isActive: json['isActive'] as bool? ?? false,
      status: json['status'] as String?,
      programType: ProgramType.parse(json['programType']),
      sourceTemplateId: json['sourceTemplateId'] as String?,
      version: json['version'] as int? ?? 0,
      days: [
        for (final (i, d) in (json['days'] as List).indexed)
          ProgramDay.fromJson(
            d as Map<String, dynamic>,
            index: i,
            warnings: warnings,
          ),
      ],
    );
  }

  final String id;
  final String name;
  final String? description;
  final bool isTemplate;
  final String status;
  final ProgramType programType;
  final String? sourceTemplateId;

  /// Gửi lại khi PUT; lệch với server → 409 VERSION_CONFLICT.
  final int version;
  final List<ProgramDay> days;

  bool get isActive => status == 'ACTIVE';
}

/// Giới hạn kỹ thuật (docs/03 §5, docs/05 §6), không phải khuyến nghị luyện tập.
abstract final class ProgramLimits {
  static const maxDays = 7;
  static const maxExercisesPerDay = 15;
  static const nameMax = 100;
  static const descriptionMax = 1000;
  static const noteMax = 500;
  static const setsMin = 1, setsMax = 10;
  static const repsMin = 1, repsMax = 100;
  static const durationMin = 5, durationMax = 7200;
  static const restMin = 0, restMax = 600;
}
