/// Kiểm tra cân nặng mục tiêu theo mục tiêu tập (khớp HealthProfileService.validTarget):
/// giảm cân → nhỏ hơn hiện tại, tăng cân → lớn hơn. Trả null nếu hợp lệ.
String? targetWeightError(FitnessGoal? goal, double? current, double? target) {
  if (goal == null || current == null || target == null) return null;
  if (goal == FitnessGoal.loseWeight && target >= current) {
    return 'Bạn chọn giảm cân nên cân nặng mục tiêu phải nhỏ hơn cân nặng hiện tại.';
  }
  if (goal == FitnessGoal.gainWeight && target <= current) {
    return 'Bạn chọn tăng cân nên cân nặng mục tiêu phải lớn hơn cân nặng hiện tại.';
  }
  return null;
}

/// Enum khớp specs.md §4.1 (Health/Nutrition) và docs/52 D2.
enum Gender {
  male('MALE', 'Nam'),
  female('FEMALE', 'Nữ'),
  other('OTHER', 'Khác'),
  unspecified('UNSPECIFIED', 'Không muốn nói');

  const Gender(this.api, this.label);

  final String api;
  final String label;
}

/// Giới tính dùng trong công thức BMR; không suy ra từ [Gender].
enum CalculationSex {
  male('MALE', 'Nam'),
  female('FEMALE', 'Nữ'),
  unspecified('UNSPECIFIED', 'Không muốn cung cấp');

  const CalculationSex(this.api, this.label);

  final String api;
  final String label;
}

enum ActivityLevel {
  sedentary('SEDENTARY', 'Ít vận động', 'Ngồi nhiều, gần như không tập'),
  light('LIGHT', 'Nhẹ', 'Tập 1–3 buổi mỗi tuần'),
  moderate('MODERATE', 'Vừa', 'Tập 3–5 buổi mỗi tuần'),
  active('ACTIVE', 'Nhiều', 'Tập 6–7 buổi mỗi tuần'),
  veryActive('VERY_ACTIVE', 'Rất nhiều', 'Lao động nặng hoặc tập 2 lần mỗi ngày');

  const ActivityLevel(this.api, this.label, this.hint);

  final String api;
  final String label;
  final String hint;
}

enum FitnessGoal {
  loseWeight('LOSE_WEIGHT', 'Giảm cân'),
  maintainWeight('MAINTAIN_WEIGHT', 'Giữ cân'),
  gainWeight('GAIN_WEIGHT', 'Tăng cân'),
  gainMuscle('GAIN_MUSCLE', 'Tăng cơ');

  const FitnessGoal(this.api, this.label);

  final String api;
  final String label;
}

enum TrainingExperience {
  beginner('BEGINNER', 'Người mới', 'Dưới 6 tháng tập đều'),
  intermediate('INTERMEDIATE', 'Trung bình', '6 tháng đến 2 năm'),
  advanced('ADVANCED', 'Nâng cao', 'Trên 2 năm tập đều');

  const TrainingExperience(this.api, this.label, this.hint);

  final String api;
  final String label;
  final String hint;
}

T? _byApi<T extends Enum>(List<T> values, Object? api, String Function(T) of) {
  if (api == null) return null;
  for (final v in values) {
    if (of(v) == api) return v;
  }
  return null;
}

/// JSON có thể trả 170 hoặc 170.0; không ép kiểu thẳng sang double.
double? numOrNull(Object? value) => (value as num?)?.toDouble();

String formatApiDate(DateTime date) =>
    '${date.year.toString().padLeft(4, '0')}-'
    '${date.month.toString().padLeft(2, '0')}-'
    '${date.day.toString().padLeft(2, '0')}';

/// Lý do INCOMPLETE (specs.md §4.1) → lời giải thích cho người dùng.
String incompleteReasonText(String? reason) => switch (reason) {
  'CALCULATION_SEX_REQUIRED' =>
    'Bạn chưa chọn giới tính dùng để tính. Hãy bổ sung ở phần sửa hồ sơ để xem '
        'BMR, TDEE và mục tiêu dinh dưỡng.',
  'UNSUPPORTED_AGE' =>
    'VieGym chưa hỗ trợ tính mục tiêu dinh dưỡng cho người dưới 18 tuổi.',
  'CALORIES_BELOW_SAFETY_THRESHOLD' =>
    'Mục tiêu calo tính ra thấp hơn ngưỡng an toàn nên VieGym không đặt mục tiêu '
        'này. Hãy điều chỉnh mục tiêu cân nặng hoặc mức hoạt động.',
  'INVALID_MACRO_RESULT' =>
    'Không chia được tỷ lệ chất dinh dưỡng hợp lệ từ dữ liệu hiện tại. Hãy '
        'điều chỉnh hồ sơ rồi thử lại.',
  _ => 'Chưa đủ dữ liệu để tính mục tiêu dinh dưỡng.',
};

/// Dữ liệu người dùng nhập. [weightKg] chỉ gửi khi tạo (POST); PUT không nhận cân nặng.
class HealthProfileInput {
  const HealthProfileInput({
    required this.dateOfBirth,
    required this.gender,
    required this.calculationSex,
    required this.heightCm,
    required this.currentWeightKg,
    required this.activityLevel,
    required this.fitnessGoal,
    required this.trainingExperience,
    this.targetWeightKg,
  });

  factory HealthProfileInput.fromJson(Map<String, dynamic> p) =>
      HealthProfileInput(
        dateOfBirth: DateTime.parse(p['dateOfBirth'] as String),
        gender:
            _byApi(Gender.values, p['gender'], (v) => v.api) ??
            Gender.unspecified,
        calculationSex:
            _byApi(CalculationSex.values, p['calculationSex'], (v) => v.api) ??
            CalculationSex.unspecified,
        heightCm: numOrNull(p['heightCm']) ?? 0,
        currentWeightKg: numOrNull(p['currentWeightKg']) ?? 0,
        activityLevel:
            _byApi(ActivityLevel.values, p['activityLevel'], (v) => v.api) ??
            ActivityLevel.moderate,
        fitnessGoal:
            _byApi(FitnessGoal.values, p['fitnessGoal'], (v) => v.api) ??
            FitnessGoal.maintainWeight,
        trainingExperience:
            _byApi(
              TrainingExperience.values,
              p['trainingExperience'],
              (v) => v.api,
            ) ??
            TrainingExperience.beginner,
        targetWeightKg: numOrNull(p['targetWeightKg']),
      );

  final DateTime dateOfBirth;
  final Gender gender;
  final CalculationSex calculationSex;
  final double heightCm;
  final double currentWeightKg;
  final ActivityLevel activityLevel;
  final FitnessGoal fitnessGoal;
  final TrainingExperience trainingExperience;
  final double? targetWeightKg;

  /// Body POST /health/profile (API_specs §3 + `targetWeightKg` theo docs/52 D3).
  Map<String, Object?> toCreateJson() => {
    ..._editable(),
    'currentWeightKg': currentWeightKg,
  };

  /// Body PUT /health/profile: không có cân nặng hiện tại.
  Map<String, Object?> toUpdateJson() => _editable();

  Map<String, Object?> _editable() => {
    'dateOfBirth': formatApiDate(dateOfBirth),
    'gender': gender.api,
    'calculationSex': calculationSex.api,
    'heightCm': heightCm,
    'activityLevel': activityLevel.api,
    'fitnessGoal': fitnessGoal.api,
    'trainingExperience': trainingExperience.api,
    if (targetWeightKg != null) 'targetWeightKg': targetWeightKg,
  };
}

class HealthMetrics {
  const HealthMetrics({this.bmi, this.bmrKcal, this.tdeeKcal});

  factory HealthMetrics.fromJson(Map<String, dynamic> json) => HealthMetrics(
    bmi: numOrNull(json['bmi']),
    bmrKcal: numOrNull(json['bmrKcal']),
    tdeeKcal: numOrNull(json['tdeeKcal']),
  );

  final double? bmi;
  final double? bmrKcal;
  final double? tdeeKcal;
}

class NutritionTarget {
  const NutritionTarget({
    required this.caloriesKcal,
    required this.proteinG,
    required this.carbsG,
    required this.fatG,
  });

  static NutritionTarget? tryFromJson(Object? json) {
    if (json is! Map<String, dynamic>) return null;
    final kcal = numOrNull(json['caloriesKcal'] ?? json['kcal']);
    if (kcal == null) return null;
    return NutritionTarget(
      caloriesKcal: kcal,
      proteinG: numOrNull(json['proteinG']) ?? 0,
      carbsG: numOrNull(json['carbsG']) ?? 0,
      fatG: numOrNull(json['fatG']) ?? 0,
    );
  }

  final double caloriesKcal;
  final double proteinG;
  final double carbsG;
  final double fatG;
}

/// Kết quả chính thức do backend tính (POST/GET metrics). App chỉ hiển thị.
class HealthResult {
  const HealthResult({
    required this.calculationStatus,
    required this.metrics,
    this.nutritionTarget,
    this.incompleteReason,
    this.profile,
  });

  /// Nhận cả `POST /health/profile` ({profile, calculationStatus, metrics, ...}) lẫn
  /// `GET /health/metrics` (phẳng: bmi, bmrKcal, ... ngay ở gốc).
  factory HealthResult.fromJson(Map<String, dynamic> json) {
    final metrics = json['metrics'];
    final profile = json['profile'];
    return HealthResult(
      calculationStatus: json['calculationStatus'] as String? ?? 'INCOMPLETE',
      metrics: HealthMetrics.fromJson(
        metrics is Map<String, dynamic> ? metrics : json,
      ),
      nutritionTarget: NutritionTarget.tryFromJson(json['nutritionTarget']),
      incompleteReason: json['incompleteReason'] as String?,
      profile: profile is Map<String, dynamic>
          ? HealthProfileInput.fromJson(profile)
          : null,
    );
  }

  final String calculationStatus;
  final HealthMetrics metrics;
  final NutritionTarget? nutritionTarget;
  final String? incompleteReason;
  final HealthProfileInput? profile;

  bool get isComplete => calculationStatus == 'COMPLETE';
}
