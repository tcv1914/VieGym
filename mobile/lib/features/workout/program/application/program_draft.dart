import '../../../../core/format/number_format.dart';
import '../../../exercise/data/exercise_models.dart';
import '../../log/presentation/log_format.dart';
import '../data/program_models.dart';

/// Bản nháp của form giáo án, giữ trong màn hình (lỗi mạng không mất dữ liệu đã nhập).
///
/// Mỗi dòng có [key] riêng, không theo vị trí: xóa hay đổi thứ tự không làm số liệu
/// nhảy sang dòng khác. Lỗi dùng cùng đường dẫn với backend
/// (`days[0].exercises[1].targetSets`) nên lỗi server hiện đúng dòng.
class ProgramDraft {
  ProgramDraft({
    this.programId,
    this.version,
    this.programType = ProgramType.custom,
    this.name = '',
    this.description = '',
    List<DraftDay>? days,
  }) : days = days ?? [];

  factory ProgramDraft.fromDetail(ProgramDetail p) => ProgramDraft(
    programId: p.id,
    version: p.version,
    programType: p.programType,
    name: p.name,
    description: p.description ?? '',
    days: [
      for (final d in p.days)
        DraftDay(
          id: d.id,
          name: d.name,
          note: d.note ?? '',
          exercises: [
            for (final e in d.exercises)
              DraftExercise(
                id: e.id,
                exerciseId: e.exerciseId,
                exerciseName: e.exerciseName,
                nameVi: e.nameVi,
                thumbnailUrl: e.thumbnailUrl,
                active: e.exerciseActive,
                sets: '${e.targetSets}',
                byDuration: e.isDuration,
                reps: e.targetRepsMin == null ? '' : '${e.targetRepsMin}',
                repsMax: e.targetRepsMax == null || e.targetRepsMax == e.targetRepsMin
                    ? ''
                    : '${e.targetRepsMax}',
                duration: e.targetDurationSeconds == null
                    ? ''
                    : '${e.targetDurationSeconds}',
                note: e.note ?? '',
                warning: e.warning,
                rest: '${e.restSeconds}',
                weight: e.targetWeightKg == null
                    ? ''
                    : kgText(e.targetWeightKg!),
              ),
          ],
        ),
    ],
  );

  /// null = giáo án mới (POST).
  final String? programId;
  final int? version;
  ProgramType programType;
  String name;
  String description;
  final List<DraftDay> days;

  bool get isNew => programId == null;

  static int _nextKey = 0;
  static int newKey() => _nextKey++;

  DraftDay addDay() {
    final day = DraftDay(name: 'Buổi ${days.length + 1}');
    days.add(day);
    return day;
  }

  static void move<T>(List<T> list, int index, int delta) {
    final target = index + delta;
    if (target < 0 || target >= list.length) return;
    final item = list.removeAt(index);
    list.insert(target, item);
  }

  /// Kiểm tra ở app trước khi gửi; server kiểm tra lại toàn bộ.
  Map<String, String> validate() {
    final errors = <String, String>{};
    if (name.trim().isEmpty) {
      errors['name'] = 'Vui lòng nhập tên giáo án';
    } else if (name.trim().length > ProgramLimits.nameMax) {
      errors['name'] = 'Tên giáo án tối đa ${ProgramLimits.nameMax} ký tự';
    }
    if (description.trim().length > ProgramLimits.descriptionMax) {
      errors['description'] =
          'Mô tả tối đa ${ProgramLimits.descriptionMax} ký tự';
    }
    if (days.isEmpty || days.length > ProgramLimits.maxDays) {
      errors['days'] = 'Giáo án có từ 1 đến ${ProgramLimits.maxDays} buổi';
    }
    for (var i = 0; i < days.length; i++) {
      final day = days[i];
      if (day.name.trim().isEmpty) {
        errors['days[$i].name'] = 'Vui lòng nhập tên buổi';
      } else if (day.name.trim().length > ProgramLimits.nameMax) {
        errors['days[$i].name'] =
            'Tên buổi tối đa ${ProgramLimits.nameMax} ký tự';
      }
      if (day.exercises.isEmpty ||
          day.exercises.length > ProgramLimits.maxExercisesPerDay) {
        errors['days[$i].exercises'] =
            'Mỗi buổi có từ 1 đến ${ProgramLimits.maxExercisesPerDay} bài';
      }
      final seen = <String>{};
      for (var j = 0; j < day.exercises.length; j++) {
        final e = day.exercises[j];
        final path = 'days[$i].exercises[$j]';
        if (!seen.add(e.exerciseId)) {
          errors['$path.exerciseId'] = 'Bài tập đã có trong buổi này';
        } else if (!e.active) {
          errors['$path.exerciseId'] =
              'Bài này đã ngừng sử dụng, hãy thay bài khác';
        }
        _range(
          errors,
          '$path.targetSets',
          e.sets,
          ProgramLimits.setsMin,
          ProgramLimits.setsMax,
          'Số hiệp',
        );
        if (e.byDuration) {
          _range(
            errors,
            '$path.targetDurationSeconds',
            e.duration,
            ProgramLimits.durationMin,
            ProgramLimits.durationMax,
            'Thời lượng',
            unit: ' giây',
          );
        } else {
          _range(
            errors,
            '$path.targetRepsMin',
            e.reps,
            ProgramLimits.repsMin,
            ProgramLimits.repsMax,
            'Số lần',
          );
          if (e.repsMax.trim().isNotEmpty) {
            _range(
              errors,
              '$path.targetRepsMax',
              e.repsMax,
              ProgramLimits.repsMin,
              ProgramLimits.repsMax,
              'Số lần tối đa',
            );
            final lo = parseWholeNumber(e.reps), hi = parseWholeNumber(e.repsMax);
            if (lo != null && hi != null && hi < lo) {
              errors['$path.targetRepsMax'] = 'Số lần tối đa phải từ $lo trở lên';
            }
          }
        }
        if (e.note.trim().length > ProgramLimits.noteMax) {
          errors['$path.note'] = 'Ghi chú tối đa ${ProgramLimits.noteMax} ký tự';
        }
        _range(
          errors,
          '$path.restSeconds',
          e.rest,
          ProgramLimits.restMin,
          ProgramLimits.restMax,
          'Thời gian nghỉ',
          unit: ' giây',
        );
        if (!e.byDuration &&
            e.weight.trim().isNotEmpty &&
            parseViDecimal(e.weight, maxDecimals: 2) == null) {
          errors['$path.targetWeightKg'] = '0–999,99, tối đa 2 số lẻ';
        }
      }
    }
    return errors;
  }

  static void _range(
    Map<String, String> errors,
    String path,
    String text,
    int min,
    int max,
    String label, {
    String unit = '',
  }) {
    final value = parseWholeNumber(text);
    if (value == null || value < min || value > max) {
      errors[path] = '$label từ $min đến $max$unit';
    }
  }

  /// Body cho POST/PUT. Chỉ gọi khi [validate] rỗng. Không gửi userId/isTemplate/dayOrder.
  Map<String, dynamic> toJson() => {
    'name': name.trim(),
    'programType': programType.code,
    'description': description.trim().isEmpty ? null : description.trim(),
    'version': ?version,
    'days': [
      for (var i = 0; i < days.length; i++)
        {
          'id': ?days[i].id,
          'dayNumber': i + 1,
          'name': days[i].name.trim(),
          'note': days[i].note.trim().isEmpty ? null : days[i].note.trim(),
          'exercises': [
            for (var j = 0; j < days[i].exercises.length; j++)
              _exerciseJson(days[i].exercises[j], j + 1),
          ],
        },
    ],
  };

  static Map<String, dynamic> _exerciseJson(DraftExercise e, int order) => {
    'id': ?e.id,
    'exerciseId': e.exerciseId,
    'sortOrder': order,
    'targetSets': parseWholeNumber(e.sets),
    'targetRepsMin': e.byDuration ? null : parseWholeNumber(e.reps),
    'targetRepsMax': e.byDuration
        ? null
        : parseWholeNumber(e.repsMax.trim().isEmpty ? e.reps : e.repsMax),
    'targetDurationSeconds': e.byDuration ? parseWholeNumber(e.duration) : null,
    'restSeconds': parseWholeNumber(e.rest),
    'note': e.note.trim().isEmpty ? null : e.note.trim(),
    // Trống = chưa đặt: bỏ khóa, server lưu NULL.
    if (!e.byDuration) 'targetWeightKg': ?parseViDecimal(e.weight, maxDecimals: 2),
  };
}

class DraftDay {
  DraftDay({this.id, this.name = '', this.note = '', List<DraftExercise>? exercises})
    : key = ProgramDraft.newKey(),
      exercises = exercises ?? [];

  final int key;

  /// ID buổi đã có trên server; gửi lại để giữ buổi (lịch đã xếp vẫn trỏ vào nó).
  final String? id;
  String name;
  String note;
  final List<DraftExercise> exercises;

  bool contains(String exerciseId) =>
      exercises.any((e) => e.exerciseId == exerciseId);
}

class DraftExercise {
  DraftExercise({
    this.id,
    required this.exerciseId,
    required this.exerciseName,
    this.nameVi,
    this.thumbnailUrl,
    this.active = true,
    this.warning,
    this.equipment,
    this.byDuration = false,
    this.sets = '3',
    this.reps = '10',
    this.repsMax = '',
    this.duration = '',
    this.note = '',
    this.rest = '60',
    this.weight = '',
  }) : key = ProgramDraft.newKey();

  final int key;

  /// ID workout_exercise đã có trên server (PUT diff theo ID); null = bài mới.
  final String? id;
  final String exerciseId;
  final String exerciseName;
  final String? nameVi;
  final String? thumbnailUrl;

  String get displayName =>
      (nameVi == null || nameVi!.trim().isEmpty) ? exerciseName : nameVi!;

  final bool active;

  /// Cảnh báo của server (bài bị ẩn).
  final String? warning;

  /// Thiết bị bài cần; null = chưa biết (màn hình tải sau để cảnh báo thiếu thiết bị).
  List<ExerciseEquipment>? equipment;

  /// true: bài theo thời lượng (cardio/mobility) thay vì số lần.
  bool byDuration;
  String sets;

  /// Số lần tối thiểu; [repsMax] trống = bằng [reps].
  String reps;
  String repsMax;
  String duration;
  String note;
  String rest;

  /// Tạ (kg) tùy chọn; trống = chưa đặt (docs/47 B3).
  String weight;

  /// Đổi sang bài [to], giữ hiệp/lần/nghỉ/ghi chú/tạ và [id] dòng trên server.
  DraftExercise replacedWith(ExerciseSummary to) => DraftExercise(
    id: id,
    exerciseId: to.id,
    exerciseName: to.name,
    nameVi: to.nameVi,
    thumbnailUrl: to.thumbnailUrl,
    equipment: to.equipment,
    byDuration: byDuration,
    sets: sets,
    reps: reps,
    repsMax: repsMax,
    duration: duration,
    note: note,
    rest: rest,
    weight: weight,
  );
}

/// "12" → 12; rỗng, số âm, có dấu chấm/phẩy → null.
int? parseWholeNumber(String text) {
  final t = text.trim();
  if (!RegExp(r'^\d{1,4}$').hasMatch(t)) return null;
  return int.parse(t);
}
