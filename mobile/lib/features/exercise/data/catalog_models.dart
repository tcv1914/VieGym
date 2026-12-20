/// Danh mục dùng chung của thư viện bài tập (docs/50 §4): nhóm cơ, thiết bị, nhãn tiếng Việt.
library;

/// `GET /muscle-groups`: `{id, code, name (VI), nameEn, region}`.
class MuscleGroup {
  const MuscleGroup({
    required this.id,
    required this.code,
    required this.name,
    this.nameEn,
    this.region,
  });

  factory MuscleGroup.fromJson(Map<String, dynamic> json) => MuscleGroup(
    id: json['id'] as String,
    code: json['code'] as String,
    name: json['name'] as String,
    nameEn: json['nameEn'] as String?,
    region: json['region'] as String?,
  );

  final String id;
  final String code;
  final String name;
  final String? nameEn;
  final String? region;
}

/// `GET /equipment`: `{id, code, name (VI), nameEn}`.
class Equipment {
  const Equipment({
    required this.id,
    required this.code,
    required this.name,
    this.nameEn,
  });

  factory Equipment.fromJson(Map<String, dynamic> json) => Equipment(
    id: json['id'] as String,
    code: json['code'] as String,
    name: json['name'] as String,
    nameEn: json['nameEn'] as String?,
  );

  final String id;
  final String code;
  final String name;
  final String? nameEn;
}

/// Một dòng trong `GET /preferences/equipment` → `equipment[]`.
class EquipmentChoice {
  const EquipmentChoice({
    required this.id,
    required this.code,
    required this.name,
    required this.selected,
  });

  factory EquipmentChoice.fromJson(Map<String, dynamic> json) =>
      EquipmentChoice(
        id: json['id'] as String,
        code: json['code'] as String,
        name: json['name'] as String,
        selected: json['selected'] as bool? ?? false,
      );

  final String id;
  final String code;
  final String name;
  final bool selected;
}

/// `GET/PUT /preferences/equipment`.
class EquipmentPreferences {
  const EquipmentPreferences({
    required this.selectedEquipmentIds,
    required this.onboardingCompleted,
    required this.equipment,
  });

  factory EquipmentPreferences.fromJson(Map<String, dynamic> json) {
    final equipment = ((json['equipment'] as List?) ?? const [])
        .map((e) => EquipmentChoice.fromJson(e as Map<String, dynamic>))
        .toList();
    final ids = json['selectedEquipmentIds'] as List?;
    return EquipmentPreferences(
      selectedEquipmentIds: ids == null
          ? {
              for (final e in equipment)
                if (e.selected) e.id,
            }
          : ids.cast<String>().toSet(),
      onboardingCompleted: json['onboardingCompleted'] as bool? ?? false,
      equipment: equipment,
    );
  }

  final Set<String> selectedEquipmentIds;
  final bool onboardingCompleted;
  final List<EquipmentChoice> equipment;
}

/// Gói thiết bị chọn nhanh (UAT bước 8). [codes] null = mọi thiết bị đang hoạt động.
class EquipmentPreset {
  const EquipmentPreset(this.key, this.label, this.description, this.codes);

  final String key;
  final String label;
  final String description;
  final Set<String>? codes;

  Set<String> idsFrom(List<EquipmentChoice> all) => {
    for (final e in all)
      if (codes == null || codes!.contains(e.code)) e.id,
  };

  static const fullGym = EquipmentPreset(
    'full-gym',
    'Full Gym',
    'Đầy đủ máy và tạ của phòng tập',
    null,
  );
  static const dumbbellBand = EquipmentPreset(
    'dumbbell-band',
    'Tạ đơn & dây kháng lực',
    'Tạ đơn, dây kháng lực, ghế tập',
    {'BODYWEIGHT', 'DUMBBELL', 'RESISTANCE_BAND', 'BENCH'},
  );
  static const home = EquipmentPreset(
    'home',
    'Tập tại nhà',
    'Không dụng cụ, xà đơn, dây kháng lực',
    {'BODYWEIGHT', 'PULL_UP_BAR', 'RESISTANCE_BAND'},
  );

  static const all = [fullGym, dumbbellBand, home];
}

String difficultyLabel(String code) => switch (code) {
  'BEGINNER' => 'Cơ bản',
  'INTERMEDIATE' => 'Trung bình',
  'ADVANCED' => 'Nâng cao',
  _ => code,
};

const difficultyCodes = ['BEGINNER', 'INTERMEDIATE', 'ADVANCED'];

/// Kiểu chuyển động (docs/49 §4.3) bằng tiếng Việt.
String movementPatternLabel(String code) => switch (code) {
  'HORIZONTAL_PUSH' => 'Đẩy ngang',
  'VERTICAL_PUSH' => 'Đẩy dọc',
  'HORIZONTAL_PULL' => 'Kéo ngang',
  'VERTICAL_PULL' => 'Kéo dọc',
  'SQUAT' => 'Ngồi xổm (squat)',
  'HINGE' => 'Gập hông',
  'LUNGE' => 'Chùng chân',
  'CARRY' => 'Mang vác',
  'ROTATION' => 'Xoay thân',
  'ANTI_ROTATION' => 'Chống xoay',
  'ISOLATION_UPPER' => 'Cô lập thân trên',
  'ISOLATION_LOWER' => 'Cô lập thân dưới',
  'CORE_FLEXION' => 'Gập bụng',
  'CARDIO' => 'Cardio',
  'MOBILITY' => 'Linh hoạt',
  _ => code,
};
