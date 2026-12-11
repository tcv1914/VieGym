import 'dart:math';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../program/data/program_models.dart';
import '../../schedule/data/schedule_models.dart';
import '../data/log_models.dart';
import '../presentation/log_format.dart';

/// Một hiệp đang nhập. Ô trống là "chưa nhập", không được hiểu là 0.
class DraftSet {
  DraftSet({this.reps = '', this.weight = ''}) : key = LogDraft.newKey();

  final int key;
  String reps;
  String weight;
}

/// Nguồn của mức tạ hiển thị ở màn thực hiện (docs/47 B4).
enum WeightSource { target, last, none }

/// Một bài của buổi. Bỏ chọn = chưa tập, không gửi lên (không tạo hiệp 0 giả).
class DraftLogExercise {
  DraftLogExercise({
    required this.exerciseId,
    required this.name,
    this.targetSets,
    this.targetReps,
    this.restSeconds,
    this.thumbnailUrl,
    this.targetWeightKg,
    this.lastWeightKg,
    this.included = true,
    List<DraftSet>? sets,
  }) : key = LogDraft.newKey(),
       sets = sets ?? [DraftSet()];

  final int key;
  final String exerciseId;
  final String name;

  /// Kế hoạch, chỉ để gợi ý.
  final int? targetSets;
  final int? targetReps;
  final int? restSeconds;
  final String? thumbnailUrl;
  final double? targetWeightKg;
  final double? lastWeightKg;
  bool included;
  final List<DraftSet> sets;

  /// Tạ hiển thị: mức trong giáo án → tạ lần trước → null ("tự chọn").
  double? get plannedWeight => targetWeightKg ?? lastWeightKg;

  WeightSource get weightSource => targetWeightKg != null
      ? WeightSource.target
      : lastWeightKg != null
      ? WeightSource.last
      : WeightSource.none;

  /// Mọi hiệp đã có số lần và mức tạ: tích nhanh được mà không cần mở chi tiết.
  bool get setsFilled =>
      sets.isNotEmpty &&
      sets.every((s) => s.reps.trim().isNotEmpty && s.weight.trim().isNotEmpty);

  /// Hiệp theo kế hoạch: targetSets hiệp × targetReps lần × tạ hiển thị (trống nếu "tự chọn").
  List<DraftSet> plannedSets() {
    final w = plannedWeight;
    return [
      for (var i = 0; i < (targetSets ?? 1); i++)
        DraftSet(
          reps: targetReps == null ? '' : '$targetReps',
          weight: w == null ? '' : kgText(w),
        ),
    ];
  }

  /// Số đã nhập khác kế hoạch (số hiệp, số lần, hoặc tạ khi kế hoạch có tạ) → "đã chỉnh".
  bool get adjusted {
    if (targetSets == null || targetReps == null) return false;
    if (sets.length != targetSets) return true;
    final w = plannedWeight;
    for (final s in sets) {
      if (int.tryParse(s.reps.trim()) != targetReps) return true;
      if (w != null && parseViDecimal(s.weight, maxDecimals: 2) != w) {
        return true;
      }
    }
    return false;
  }

  /// Thay toàn bộ hiệp bằng [values] (từ màn chi tiết bài), giữ key bài.
  void replaceSets(List<DraftSet> values) {
    sets
      ..clear()
      ..addAll(values);
  }

  /// Ô số lần còn trống được điền số lần dự kiến; mức tạ vẫn để người dùng nhập.
  void fillPlannedReps() {
    if (targetReps == null) return;
    for (final s in sets) {
      if (s.reps.trim().isEmpty) s.reps = '$targetReps';
    }
  }
}

/// UUID v4 cho `clientRequestId` của tập tự do.
String newClientRequestId([Random? random]) {
  final r = random ?? Random.secure();
  final bytes = List<int>.generate(16, (_) => r.nextInt(256));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  String hex(int from, int to) => bytes
      .sublist(from, to)
      .map((b) => b.toRadixString(16).padLeft(2, '0'))
      .join();
  return '${hex(0, 4)}-${hex(4, 6)}-${hex(6, 8)}-${hex(8, 10)}-${hex(10, 16)}';
}

/// Bản nháp ghi buổi tập, giữ trong màn hình: lỗi mạng hay 409 không làm mất dữ liệu.
///
/// Ba chế độ:
/// - theo lịch ([LogDraft.fromSchedule]): lịch hôm nay → bắt đầu = lúc mở form, kết thúc = lần
///   bấm lưu đầu tiên (giữ nguyên khi gửi lại). Lịch ngày đã qua → không gửi giờ.
/// - tự do ([LogDraft.free]): không có lịch; `clientRequestId` sinh một lần khi mở form và giữ
///   nguyên khi gửi lại để server chống trùng (409 WORKOUT_ALREADY_LOGGED).
/// - sửa ([LogDraft.fromLog]): nạp log đã lưu, gửi PUT kèm `revision`; giữ nguyên giờ đã ghi.
class LogDraft {
  LogDraft({
    this.scheduleId,
    required this.exercises,
    this.startedAt,
    this.clientRequestId,
    this.workoutName = '',
    this.workoutDate,
    this.editingId,
    this.revision,
    this.isFreeLog = false,
    this._today,
    this._openedAt,
  });

  factory LogDraft.fromSchedule(
    ScheduleDetail detail, {
    required DateTime now,
  }) {
    final s = detail.item;
    final isToday = s.date == DateTime.utc(now.year, now.month, now.day);
    // Màn thực hiện (docs/47 B4): bài chưa tích; hiệp điền sẵn theo kế hoạch để tích nhanh.
    final draft = LogDraft(
      scheduleId: s.id,
      startedAt: isToday ? now : null,
      exercises: [
        for (final ProgramExercise e in detail.exercises)
          DraftLogExercise(
            exerciseId: e.exerciseId,
            name: e.exerciseName,
            targetSets: e.targetSets,
            targetReps: e.targetReps,
            restSeconds: e.restSeconds,
            thumbnailUrl: e.thumbnailUrl,
            targetWeightKg: e.targetWeightKg,
            lastWeightKg: e.lastWeightKg,
            included: false,
            sets: <DraftSet>[],
          ),
      ],
    );
    for (final e in draft.exercises) {
      e.sets.addAll(e.plannedSets());
    }
    return draft;
  }

  /// Tập tự do: danh sách bài rỗng, ngày mặc định hôm nay.
  factory LogDraft.free({
    required DateTime now,
    String? clientRequestId,
    String name = defaultFreeName,
  }) => LogDraft(
    exercises: [],
    startedAt: now,
    clientRequestId: clientRequestId ?? newClientRequestId(),
    workoutName: name,
    workoutDate: dateOnly(now),
    isFreeLog: true,
    today: dateOnly(now),
    openedAt: now,
  );

  /// Sửa buổi đã ghi: nạp dữ liệu và giờ đã lưu (null giữ null, không tự thêm giờ).
  factory LogDraft.fromLog(LogDetail log, {required DateTime now}) {
    final s = log.summary;
    final draft = LogDraft(
      scheduleId: s.scheduleId,
      startedAt: s.startedAt,
      workoutName: s.workoutName,
      workoutDate: s.workoutDate,
      editingId: s.id,
      revision: s.revision,
      isFreeLog: s.free,
      today: dateOnly(now),
      exercises: [
        for (final e in log.exercises)
          DraftLogExercise(
            exerciseId: e.exerciseId,
            name: e.exerciseName,
            sets: [
              for (final set in e.sets)
                DraftSet(reps: '${set.reps}', weight: kgText(set.weightKg)),
            ],
          ),
      ],
    );
    draft.endedAt = s.endedAt;
    draft.note = log.note ?? '';
    return draft;
  }

  static const defaultFreeName = 'Tập tự do';

  /// Null khi tập tự do.
  final String? scheduleId;

  /// Chỉ có khi tạo buổi tự do; sinh một lần, giữ khi gửi lại.
  final String? clientRequestId;

  /// Tên buổi (chỉ gửi với buổi tự do).
  String workoutName;

  /// Ngày tập của buổi (đổi được khi tạo tự do; khi sửa chỉ để hiển thị).
  DateTime? workoutDate;

  /// Có giá trị khi đang sửa log này.
  final String? editingId;
  final int? revision;

  /// Buổi tự do (không gắn lịch).
  final bool isFreeLog;

  final List<DraftLogExercise> exercises;
  DateTime? startedAt;
  DateTime? endedAt;
  String note = '';

  final DateTime? _today;
  final DateTime? _openedAt;

  bool get isEdit => editingId != null;

  /// Tạo buổi tự do mới (không phải sửa).
  bool get isNewFree => clientRequestId != null && !isEdit;

  /// Có ô tên buổi: tạo tự do hoặc sửa buổi tự do.
  bool get hasName => isFreeLog;

  static int _nextKey = 0;
  static int newKey() => _nextKey++;

  List<DraftLogExercise> get included =>
      exercises.where((e) => e.included).toList();

  int get setCount => included.fold(0, (sum, e) => sum + e.sets.length);

  /// Đổi ngày của buổi tự do. Chỉ hôm nay mới có giờ bắt đầu; ngày đã qua là ghi muộn, không giờ.
  void setWorkoutDate(DateTime date) {
    final d = dateOnly(date);
    workoutDate = d;
    startedAt = d == _today ? _openedAt : null;
    if (startedAt == null) endedAt = null;
  }

  /// Thêm bài từ thư viện (tập tự do hoặc khi sửa), kèm một hiệp trống.
  DraftLogExercise addExercise(String exerciseId, String name) {
    final e = DraftLogExercise(exerciseId: exerciseId, name: name);
    exercises.add(e);
    return e;
  }

  /// Lỗi theo đường dẫn giống backend (`exercises[0].sets[1].reps`), chỉ số theo danh sách
  /// bài được gửi (đã bỏ bài không chọn).
  Map<String, String> validate() {
    final errors = <String, String>{};
    if (hasName) {
      final n = workoutName.trim();
      if (n.isEmpty || n.length > LogLimits.workoutNameMax) {
        errors['workoutName'] =
            'Tên buổi từ 1 đến ${LogLimits.workoutNameMax} ký tự';
      }
    }
    if (isNewFree) {
      final d = workoutDate;
      final today = _today;
      if (d == null) {
        errors['workoutDate'] = 'Chọn ngày tập';
      } else if (today != null) {
        if (d.isAfter(today)) {
          errors['workoutDate'] = 'Không chọn ngày trong tương lai';
        } else if (d.isBefore(addDays(today, -LogLimits.freeBackDays))) {
          errors['workoutDate'] =
              'Chỉ ghi lùi tối đa ${LogLimits.freeBackDays} ngày';
        }
      }
    }
    final list = included;
    if (list.isEmpty) {
      errors['exercises'] = 'Chọn ít nhất một bài đã tập';
    } else if (list.length > LogLimits.maxExercises) {
      errors['exercises'] = 'Tối đa ${LogLimits.maxExercises} bài mỗi buổi';
    }
    for (var i = 0; i < list.length; i++) {
      final sets = list[i].sets;
      if (sets.isEmpty || sets.length > LogLimits.maxSets) {
        errors['exercises[$i].sets'] =
            'Mỗi bài từ 1 đến ${LogLimits.maxSets} hiệp';
      }
      for (var j = 0; j < sets.length; j++) {
        final path = 'exercises[$i].sets[$j]';
        final reps = int.tryParse(sets[j].reps.trim());
        if (sets[j].reps.trim().isEmpty) {
          errors['$path.reps'] = 'Nhập số lần';
        } else if (reps == null ||
            reps < LogLimits.repsMin ||
            reps > LogLimits.repsMax) {
          errors['$path.reps'] =
              'Số lần nguyên từ ${LogLimits.repsMin} đến ${LogLimits.repsMax}';
        }
        if (sets[j].weight.trim().isEmpty) {
          errors['$path.weightKg'] = 'Nhập kg (0 nếu không tạ)';
        } else if (parseViDecimal(sets[j].weight, maxDecimals: 2) == null) {
          errors['$path.weightKg'] = '0–999,99, tối đa 2 số lẻ';
        }
      }
    }
    if (note.trim().length > LogLimits.noteMax) {
      errors['note'] = 'Ghi chú tối đa ${LogLimits.noteMax} ký tự';
    }
    return errors;
  }

  List<Map<String, dynamic>> _exercisePayload() => [
    for (final e in included)
      {
        'exerciseId': e.exerciseId,
        'sets': [
          for (final s in e.sets)
            {
              'reps': int.parse(s.reps.trim()),
              'weightKg': parseViDecimal(s.weight, maxDecimals: 2),
            },
        ],
      },
  ];

  /// Body POST (tạo mới) hoặc PUT (sửa). Gọi sau [validate] không lỗi. [submittedAt] chỉ được ghi
  /// ở lần đầu; khi sửa thì giữ nguyên giờ đã lưu.
  Map<String, dynamic> toPayload(DateTime submittedAt) {
    final trimmed = note.trim();
    final noteValue = trimmed.isEmpty ? null : trimmed;
    if (isEdit) {
      return {
        'revision': revision,
        if (isFreeLog) 'workoutName': workoutName.trim(),
        'startedAt': startedAt?.toUtc().toIso8601String(),
        'endedAt': endedAt?.toUtc().toIso8601String(),
        'note': noteValue,
        'exercises': _exercisePayload(),
      };
    }
    if (startedAt != null) endedAt ??= submittedAt;
    return {
      'scheduleId': scheduleId,
      if (isNewFree) ...{
        'clientRequestId': clientRequestId,
        'workoutName': workoutName.trim(),
        'workoutDate': isoDate(workoutDate!),
      },
      'startedAt': startedAt?.toUtc().toIso8601String(),
      'endedAt': endedAt?.toUtc().toIso8601String(),
      'note': noteValue,
      'exercises': _exercisePayload(),
    };
  }

  /// Đường dẫn lỗi `exercises[i]...` → bài tương ứng trong danh sách đầy đủ (kể cả bài bỏ chọn).
  DraftLogExercise? exerciseForPath(int includedIndex) {
    final list = included;
    return includedIndex < list.length ? list[includedIndex] : null;
  }
}
