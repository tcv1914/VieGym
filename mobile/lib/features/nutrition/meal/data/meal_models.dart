import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';

/// docs/54 §3. Số liệu do server tính từ snapshot lúc thêm món; app chỉ hiển thị và xem trước,
/// không tự cộng tổng để lưu.
enum MealType {
  breakfast('BREAKFAST', 'Bữa sáng'),
  lunch('LUNCH', 'Bữa trưa'),
  dinner('DINNER', 'Bữa tối'),
  snack('SNACK', 'Bữa phụ');

  const MealType(this.code, this.label);

  final String code;
  final String label;

  /// null khi mã lạ (server thêm loại bữa mới): bỏ qua thay vì làm hỏng cả màn.
  static MealType? tryFromCode(String? code) {
    for (final t in values) {
      if (t.code == code) return t;
    }
    return null;
  }

  static MealType fromCode(String code) =>
      tryFromCode(code) ?? MealType.snack;
}

double _num(Object? v) => (v as num).toDouble();
double? _numOrNull(Object? v) => v == null ? null : (v as num).toDouble();

class Nutrients {
  const Nutrients({
    required this.kcal,
    required this.protein,
    required this.carbs,
    required this.fat,
  });

  static const zero = Nutrients(kcal: 0, protein: 0, carbs: 0, fat: 0);

  factory Nutrients.fromJson(Map<String, dynamic> json) => Nutrients(
    kcal: _num(json['caloriesKcal'] ?? json['kcal']),
    protein: _num(json['proteinG']),
    carbs: _num(json['carbsG']),
    fat: _num(json['fatG']),
  );

  static Nutrients? fromJsonOrNull(Object? json) =>
      json == null ? null : Nutrients.fromJson(json as Map<String, dynamic>);

  final double kcal;
  final double protein;
  final double carbs;
  final double fat;

  Nutrients operator +(Nutrients o) => Nutrients(
    kcal: kcal + o.kcal,
    protein: protein + o.protein,
    carbs: carbs + o.carbs,
    fat: fat + o.fat,
  );
}

/// Cảnh báo không chặn (D3): `CALORIES_OVER|PROTEIN_OVER|CARBS_OVER|FAT_OVER`.
class MealWarning {
  const MealWarning({
    required this.code,
    required this.overBy,
    required this.targetValue,
  });

  factory MealWarning.fromJson(Map<String, dynamic> json) => MealWarning(
    code: json['code'] as String,
    overBy: _num(json['overBy']),
    targetValue: _numOrNull(json['targetValue']),
  );

  final String code;
  final double overBy;
  final double? targetValue;

  /// Câu hiển thị tiếng Việt, vd "Vượt calo 120,5 kcal".
  String get text {
    final amount = formatViCompact(overBy, maxDecimals: 1);
    return switch (code) {
      'CALORIES_OVER' => 'Vượt calo $amount kcal',
      'PROTEIN_OVER' => 'Vượt đạm $amount g',
      'CARBS_OVER' => 'Vượt tinh bột $amount g',
      'FAT_OVER' => 'Vượt chất béo $amount g',
      _ => 'Vượt mục tiêu $amount',
    };
  }
}

class MealEntry {
  const MealEntry({
    required this.id,
    required this.foodId,
    required this.foodName,
    required this.mealType,
    this.mealSortOrder = 1,
    required this.servingMultiplier,
    this.inputAmount,
    this.inputUnit,
    this.servingSize,
    this.servingUnit,
    required this.nutrition,
    this.estimated = false,
    this.note,
    this.eaten = false,
    this.eatenAt,
    this.imageUrl,
  });

  factory MealEntry.fromJson(
    Map<String, dynamic> json, {
    required MealType mealType,
    int mealSortOrder = 1,
  }) => MealEntry(
    id: json['id'] as String,
    foodId: json['foodId'] as String,
    foodName: json['foodName'] as String,
    mealType: mealType,
    mealSortOrder: mealSortOrder,
    servingMultiplier: _num(json['servingMultiplier']),
    inputAmount: _numOrNull(json['inputAmount']),
    inputUnit: json['inputUnit'] as String?,
    servingSize: _numOrNull(json['servingSize']),
    servingUnit: json['servingUnit'] as String?,
    nutrition: Nutrients.fromJson(json['nutrition'] as Map<String, dynamic>),
    estimated: json['estimated'] as bool? ?? false,
    note: json['note'] as String?,
    eaten: json['eaten'] as bool? ?? false,
    eatenAt: json['eatenAt'] == null
        ? null
        : DateTime.parse(json['eatenAt'] as String).toLocal(),
    imageUrl: json['imageUrl'] as String?,
  );

  MealEntry withEaten(bool value) => MealEntry(
    id: id,
    foodId: foodId,
    foodName: foodName,
    mealType: mealType,
    mealSortOrder: mealSortOrder,
    servingMultiplier: servingMultiplier,
    inputAmount: inputAmount,
    inputUnit: inputUnit,
    servingSize: servingSize,
    servingUnit: servingUnit,
    nutrition: nutrition,
    estimated: estimated,
    note: note,
    eaten: value,
    eatenAt: value ? (eatenAt ?? DateTime.now()) : null,
    imageUrl: imageUrl,
  );

  final String id;
  final String foodId;

  /// Tên lúc thêm; món bị đổi tên/ẩn sau đó vẫn hiện tên này.
  final String foodName;
  final MealType mealType;
  final int mealSortOrder;
  final double servingMultiplier;

  /// Chỉ có khi nhập theo gram (`inputUnit == 'GRAM'`).
  final double? inputAmount;
  final String? inputUnit;

  /// Khẩu phần của món lúc thêm (gam nếu [servingUnit] là "g").
  final double? servingSize;
  final String? servingUnit;

  /// Tổng dinh dưỡng của mục (đã nhân [servingMultiplier]).
  final Nutrients nutrition;
  final bool estimated;
  final String? note;

  /// Cờ hiển thị; `consumed` của server tính mọi món (D10).
  final bool eaten;
  final DateTime? eatenAt;

  /// Ảnh hiện tại của món (không snapshot); null khi món không có ảnh.
  final String? imageUrl;

  bool get enteredByGram => inputUnit == 'GRAM' && inputAmount != null;

  /// Gam của một khẩu phần; null → món không hỗ trợ nhập gram.
  double? get gramsPerServing =>
      servingUnit == 'g' && (servingSize ?? 0) > 0 ? servingSize : null;

  /// Dinh dưỡng một khẩu phần, suy từ tổng / hệ số (dùng xem trước khi sửa).
  Nutrients get perServing => servingMultiplier <= 0
      ? nutrition
      : Nutrients(
          kcal: nutrition.kcal / servingMultiplier,
          protein: nutrition.protein / servingMultiplier,
          carbs: nutrition.carbs / servingMultiplier,
          fat: nutrition.fat / servingMultiplier,
        );
}

class MealPlan {
  const MealPlan({
    this.id,
    required this.date,
    required this.meals,
    this.targetSource = 'CURRENT',
    this.target,
    this.consumed = Nutrients.zero,
    this.eaten = Nutrients.zero,
    this.remaining,
    this.warnings = const [],
  });

  factory MealPlan.fromJson(Map<String, dynamic> json) {
    final grouped = <MealType, List<MealEntry>>{
      for (final t in MealType.values) t: <MealEntry>[],
    };
    final sections = [...(json['meals'] as List? ?? const [])]
      ..sort(
        (a, b) => ((a as Map)['sortOrder'] as int? ?? 1).compareTo(
          (b as Map)['sortOrder'] as int? ?? 1,
        ),
      );
    for (final s in sections) {
      final section = s as Map<String, dynamic>;
      final type = MealType.tryFromCode(section['mealType'] as String?);
      if (type == null) continue;
      final order = section['sortOrder'] as int? ?? 1;
      for (final e in (section['entries'] as List? ?? const [])) {
        grouped[type]!.add(
          MealEntry.fromJson(
            e as Map<String, dynamic>,
            mealType: type,
            mealSortOrder: order,
          ),
        );
      }
    }
    final eatenFromEntries = _sumEaten(grouped);
    return MealPlan(
      id: json['id'] as String?,
      date: parseIsoDate(json['planDate'] as String),
      meals: grouped,
      targetSource: json['targetSource'] as String? ?? 'CURRENT',
      target: Nutrients.fromJsonOrNull(json['target']),
      consumed: Nutrients.fromJsonOrNull(json['consumed']) ?? Nutrients.zero,
      eaten: Nutrients.fromJsonOrNull(json['eaten']) ?? eatenFromEntries,
      remaining: Nutrients.fromJsonOrNull(json['remaining']),
      warnings: [
        for (final w in (json['warnings'] as List? ?? const []))
          MealWarning.fromJson(w as Map<String, dynamic>),
      ],
    );
  }

  static Nutrients _sumEaten(Map<MealType, List<MealEntry>> meals) => meals
      .values
      .expand((l) => l)
      .where((e) => e.eaten)
      .fold(Nutrients.zero, (sum, e) => sum + e.nutrition);

  /// Bản sao với các món thỏa [test] đổi cờ đã ăn (cập nhật lạc quan). `consumed` không đổi,
  /// `eaten` tính lại từ các món đã tích.
  MealPlan withEaten(bool Function(MealEntry) test, bool eaten) =>
      _withEntries((e) => test(e) ? e.withEaten(eaten) : e);

  /// Khôi phục cờ đã ăn từng món theo [states] (id → đã ăn); món không có trong map giữ nguyên.
  MealPlan withEatenStates(Map<String, bool> states) => _withEntries(
    (e) => states.containsKey(e.id) && states[e.id] != e.eaten
        ? e.withEaten(states[e.id]!)
        : e,
  );

  MealPlan _withEntries(MealEntry Function(MealEntry) map) {
    final next = {
      for (final t in MealType.values)
        t: [for (final e in meals[t] ?? const <MealEntry>[]) map(e)],
    };
    return MealPlan(
      id: id,
      date: date,
      meals: next,
      targetSource: targetSource,
      target: target,
      consumed: consumed,
      eaten: _sumEaten(next),
      remaining: remaining,
      warnings: warnings,
    );
  }

  /// null khi chưa có plan.
  final String? id;
  final DateTime date;
  final Map<MealType, List<MealEntry>> meals;

  /// `SNAPSHOT` = mục tiêu đã chụp lúc tạo plan; `CURRENT` = mục tiêu hiện hành.
  final String targetSource;

  /// null khi chưa có hồ sơ sức khỏe: không có cơ sở so sánh, KHÔNG phải 0 kcal.
  final Nutrients? target;

  /// Tổng mọi món (D10).
  final Nutrients consumed;

  /// Tổng chỉ các món đã tích ăn.
  final Nutrients eaten;

  /// Âm = vượt mục tiêu.
  final Nutrients? remaining;
  final List<MealWarning> warnings;

  bool get isSnapshot => targetSource == 'SNAPSHOT';

  int get entryCount => meals.values.fold(0, (n, l) => n + l.length);

  Nutrients mealTotal(MealType type) => (meals[type] ?? const <MealEntry>[])
      .fold(Nutrients.zero, (sum, e) => sum + e.nutrition);
}

/// Số lượng nhập cho một mục: đúng một trong hai (D2).
class EntryAmount {
  const EntryAmount.servings(double value)
    : servingMultiplier = value,
      inputAmount = null;
  const EntryAmount.grams(double value)
    : inputAmount = value,
      servingMultiplier = null;

  final double? servingMultiplier;

  /// Gam (kèm `inputUnit: GRAM` khi gửi).
  final double? inputAmount;

  @override
  bool operator ==(Object other) =>
      other is EntryAmount &&
      other.servingMultiplier == servingMultiplier &&
      other.inputAmount == inputAmount;

  @override
  int get hashCode => Object.hash(servingMultiplier, inputAmount);
}

/// BR-N02: > 0, ≤ 20, tối đa 2 chữ số lẻ. Nhận "1,5" hoặc "1.5". Sai → null.
double? parseServings(String text) {
  final normalized = text.trim().replaceAll(',', '.');
  if (!RegExp(r'^\d{1,2}(\.\d{1,2})?$').hasMatch(normalized)) return null;
  final value = double.parse(normalized);
  if (value <= 0 || value > 20) return null;
  return value;
}

/// D2: 0,1–5000 g, tối đa 2 chữ số lẻ. Nhận "150,5" hoặc "150.5". Sai → null.
double? parseGrams(String text) {
  final normalized = text.trim().replaceAll(',', '.');
  if (!RegExp(r'^\d{1,4}(\.\d{1,2})?$').hasMatch(normalized)) return null;
  final value = double.parse(normalized);
  if (value < 0.1 || value > 5000) return null;
  return value;
}

/// Xem trước trên app trước khi lưu; số chính thức là của server sau khi lưu.
double previewKcal(double servings, double kcalPerServing) =>
    (servings * kcalPerServing * 100).roundToDouble() / 100;
