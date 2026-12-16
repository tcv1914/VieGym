/// Shape bài tập theo contract docs/50 §4. ID là chuỗi UUID.
///
/// `equipment` của item là MẢNG `{id, code, name, required}`; enum chuỗi cũ nằm ở
/// `legacyEquipment` (deprecated). Parser vẫn nhận shape cũ để không vỡ khi backend
/// chưa chuyển xong.
library;

import '../../../core/ui/catalog_media.dart';

/// Điều kiện tìm hiện tại. So sánh theo giá trị để biết truy vấn có thực sự đổi.
class ExerciseQuery {
  const ExerciseQuery({
    this.keyword = '',
    this.muscleGroupId,
    this.equipmentId,
    this.difficulty,
    this.compatibleOnly = false,
  });

  final String keyword;
  final String? muscleGroupId;
  final String? equipmentId;
  final String? difficulty;

  /// "Phù hợp thiết bị của tôi" → `compatibleWithMyEquipment=true`.
  final bool compatibleOnly;

  /// Số điều kiện trong bộ lọc (không tính từ khóa và công tắc thiết bị).
  int get filterCount =>
      [muscleGroupId, equipmentId, difficulty].where((v) => v != null).length;

  bool get isEmpty =>
      keyword.trim().isEmpty && filterCount == 0 && !compatibleOnly;

  ExerciseQuery copyWith({String? keyword, bool? compatibleOnly}) =>
      ExerciseQuery(
        keyword: keyword ?? this.keyword,
        muscleGroupId: muscleGroupId,
        equipmentId: equipmentId,
        difficulty: difficulty,
        compatibleOnly: compatibleOnly ?? this.compatibleOnly,
      );

  ExerciseQuery withKeyword(String value) => copyWith(keyword: value);

  /// Đặt lại cả ba bộ lọc (null = bỏ điều kiện đó).
  ExerciseQuery withFilters({
    String? muscleGroupId,
    String? equipmentId,
    String? difficulty,
  }) => ExerciseQuery(
    keyword: keyword,
    muscleGroupId: muscleGroupId,
    equipmentId: equipmentId,
    difficulty: difficulty,
    compatibleOnly: compatibleOnly,
  );

  /// Bỏ tham số trống; backend tự chuẩn hóa từ khóa (trim, bỏ dấu, tên EN + VI).
  Map<String, String> toQueryParameters({
    required int page,
    required int size,
  }) => {
    if (keyword.trim().isNotEmpty) 'q': keyword.trim(),
    'muscleGroupId': ?muscleGroupId,
    'equipmentId': ?equipmentId,
    'difficulty': ?difficulty,
    if (compatibleOnly) 'compatibleWithMyEquipment': 'true',
    'page': '$page',
    'size': '$size',
  };

  @override
  bool operator ==(Object other) =>
      other is ExerciseQuery &&
      other.keyword.trim() == keyword.trim() &&
      other.muscleGroupId == muscleGroupId &&
      other.equipmentId == equipmentId &&
      other.difficulty == difficulty &&
      other.compatibleOnly == compatibleOnly;

  @override
  int get hashCode => Object.hash(
    keyword.trim(),
    muscleGroupId,
    equipmentId,
    difficulty,
    compatibleOnly,
  );
}

/// Nhóm cơ gắn với bài: `{id, code, name, role?}`; role `PRIMARY` / `SECONDARY`.
class ExerciseMuscle {
  const ExerciseMuscle({
    required this.id,
    required this.code,
    required this.name,
    this.role = 'PRIMARY',
  });

  factory ExerciseMuscle.fromJson(Map<String, dynamic> json) => ExerciseMuscle(
    id: json['id'] as String? ?? '',
    code: json['code'] as String,
    name: json['name'] as String? ?? json['code'] as String,
    role: json['role'] as String? ?? 'PRIMARY',
  );

  final String id;
  final String code;
  final String name;
  final String role;

  bool get isPrimary => role != 'SECONDARY';
}

/// Thiết bị của bài: `{id, code, name, required}`.
class ExerciseEquipment {
  const ExerciseEquipment({
    required this.id,
    required this.code,
    required this.name,
    this.required = true,
  });

  factory ExerciseEquipment.fromJson(Map<String, dynamic> json) =>
      ExerciseEquipment(
        id: json['id'] as String? ?? '',
        code: json['code'] as String,
        name: json['name'] as String? ?? json['code'] as String,
        required: json['required'] as bool? ?? true,
      );

  final String id;
  final String code;
  final String name;
  final bool required;
}

List<T> _list<T>(Object? raw, T Function(Map<String, dynamic>) parse) =>
    raw is List
    ? raw.whereType<Map<String, dynamic>>().map(parse).toList()
    : <T>[];

/// Mảng chuỗi (JSONB) hoặc chuỗi cũ mỗi dòng một mục.
List<String> _textList(Object? raw) {
  if (raw is List) {
    return raw
        .map((e) => e.toString().trim())
        .where((e) => e.isNotEmpty)
        .toList();
  }
  if (raw is String) {
    return raw
        .split('\n')
        .map((line) => line.trim())
        .where((line) => line.isNotEmpty)
        .toList();
  }
  return const [];
}

class ExerciseSummary {
  const ExerciseSummary({
    required this.id,
    required this.name,
    required this.difficulty,
    this.nameVi,
    this.slug,
    this.movementPattern,
    this.primaryMuscleGroups = const [],
    this.equipment = const [],
    this.favorite = false,
    this.muscleGroup,
    this.legacyEquipment,
    this.thumbnailUrl,
  });

  factory ExerciseSummary.fromJson(Map<String, dynamic> json) {
    final rawEquipment = json['equipment'];
    var primary = _list(json['primaryMuscleGroups'], ExerciseMuscle.fromJson);
    if (primary.isEmpty && json['muscleGroups'] is List) {
      primary = _list(
        json['muscleGroups'],
        ExerciseMuscle.fromJson,
      ).where((m) => m.isPrimary).toList();
    }
    return ExerciseSummary(
      id: json['id'] as String,
      name: json['name'] as String,
      nameVi: json['nameVi'] as String?,
      slug: json['slug'] as String?,
      difficulty: json['difficulty'] as String? ?? '',
      movementPattern: json['movementPattern'] as String?,
      primaryMuscleGroups: primary,
      equipment: _list(rawEquipment, ExerciseEquipment.fromJson),
      favorite: json['favorite'] as bool? ?? false,
      muscleGroup: json['muscleGroup'] as String?,
      legacyEquipment:
          json['legacyEquipment'] as String? ??
          (rawEquipment is String ? rawEquipment : null),
      thumbnailUrl: json['thumbnailUrl'] as String?,
    );
  }

  final String id;

  /// Tên tiếng Anh (chuẩn của bộ dữ liệu), hiển thị nổi bật.
  final String name;
  final String? nameVi;
  final String? slug;
  final String difficulty;
  final String? movementPattern;
  final List<ExerciseMuscle> primaryMuscleGroups;
  final List<ExerciseEquipment> equipment;
  final bool favorite;

  /// Deprecated (enum cũ), chỉ để tương thích.
  final String? muscleGroup;
  final String? legacyEquipment;
  final String? thumbnailUrl;

  List<ExerciseEquipment> get requiredEquipment =>
      equipment.where((e) => e.required).toList();

  ExerciseSummary copyWith({bool? favorite}) => ExerciseSummary(
    id: id,
    name: name,
    nameVi: nameVi,
    slug: slug,
    difficulty: difficulty,
    movementPattern: movementPattern,
    primaryMuscleGroups: primaryMuscleGroups,
    equipment: equipment,
    favorite: favorite ?? this.favorite,
    muscleGroup: muscleGroup,
    legacyEquipment: legacyEquipment,
    thumbnailUrl: thumbnailUrl,
  );
}

class ExercisePage {
  const ExercisePage({
    required this.items,
    required this.page,
    required this.totalItems,
    required this.hasNext,
  });

  factory ExercisePage.fromJson(Map<String, dynamic> json) => ExercisePage(
    items: (json['content'] as List)
        .map((e) => ExerciseSummary.fromJson(e as Map<String, dynamic>))
        .toList(),
    page: json['page'] as int? ?? 0,
    totalItems: json['totalElements'] as int? ?? 0,
    hasNext: json['hasNext'] as bool? ?? false,
  );

  final List<ExerciseSummary> items;
  final int page;
  final int totalItems;
  final bool hasNext;
}

class ExerciseDetail {
  static final _youtube = RegExp(
    r'^https://www\.youtube\.com/watch\?v=[A-Za-z0-9_-]{11}$',
  );

  const ExerciseDetail({
    this.media = const [],
    this.youtubeUrl,
    required this.summary,
    this.description,
    this.steps = const [],
    this.commonMistakes = const [],
    this.safetyNotes = const [],
    this.muscleGroups = const [],
    this.contentSource,
  });

  factory ExerciseDetail.fromJson(Map<String, dynamic> json) {
    final description = (json['description'] as String?)?.trim();
    final link = json['youtubeUrl'];
    return ExerciseDetail(
      youtubeUrl: link is String && _youtube.hasMatch(link) ? link : null,
      media: CatalogAsset.parse(json['media']),
      summary: ExerciseSummary.fromJson(json),
      description: description == null || description.isEmpty
          ? null
          : description,
      steps: _textList(json['instructionSteps'] ?? json['instructions']),
      commonMistakes: _textList(json['commonMistakes']),
      safetyNotes: _textList(json['safetyNotes']),
      muscleGroups: _list(json['muscleGroups'], ExerciseMuscle.fromJson),
      contentSource: json['contentSource'] as String?,
    );
  }

  final List<CatalogAsset> media;
  final String? youtubeUrl;
  final ExerciseSummary summary;
  final String? description;
  final List<String> steps;
  final List<String> commonMistakes;
  final List<String> safetyNotes;

  /// Mọi nhóm cơ kèm role; rỗng thì dùng [ExerciseSummary.primaryMuscleGroups].
  final List<ExerciseMuscle> muscleGroups;
  final String? contentSource;

  List<ExerciseMuscle> get allMuscles =>
      muscleGroups.isNotEmpty ? muscleGroups : summary.primaryMuscleGroups;

  List<ExerciseMuscle> get primaryMuscles =>
      allMuscles.where((m) => m.isPrimary).toList();

  List<ExerciseMuscle> get secondaryMuscles =>
      allMuscles.where((m) => !m.isPrimary).toList();

  ExerciseDetail copyWith({bool? favorite}) => ExerciseDetail(
    youtubeUrl: youtubeUrl,
    summary: summary.copyWith(favorite: favorite),
    description: description,
    steps: steps,
    commonMistakes: commonMistakes,
    safetyNotes: safetyNotes,
    muscleGroups: muscleGroups,
    media: media,
    contentSource: contentSource,
  );
}
