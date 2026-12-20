import 'dart:convert';
import 'dart:math';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../../../core/format/number_format.dart';
import '../../log/presentation/log_format.dart';
import '../data/session_models.dart';

/// Một hiệp đang nhập. Ô trống là "chưa nhập", không được hiểu là 0.
class SetEntry {
  SetEntry({this.reps = '', this.weight = '', this.duration = '', this.done = false});

  factory SetEntry.fromJson(Map<String, dynamic> j) => SetEntry(
    reps: j['reps'] as String? ?? '',
    weight: j['weight'] as String? ?? '',
    duration: j['duration'] as String? ?? '',
    done: j['done'] as bool? ?? false,
  );

  String reps;
  String weight;
  String duration;
  bool done;

  Map<String, dynamic> toJson() => {
    'reps': reps,
    'weight': weight,
    'duration': duration,
    'done': done,
  };
}

class ExerciseEntry {
  ExerciseEntry({required this.exerciseId, required this.sets});

  factory ExerciseEntry.fromJson(Map<String, dynamic> j) => ExerciseEntry(
    exerciseId: j['exerciseId'] as String,
    sets: [
      for (final s in (j['sets'] as List)) SetEntry.fromJson(s as Map<String, dynamic>),
    ],
  );

  final String exerciseId;
  final List<SetEntry> sets;

  Map<String, dynamic> toJson() => {
    'exerciseId': exerciseId,
    'sets': [for (final s in sets) s.toJson()],
  };
}

/// Bản nháp buổi tập lưu trên máy để khôi phục khi app bị tắt (docs/53 MH15/16).
/// Server vẫn là nguồn chính của trạng thái/giờ; nháp chỉ giữ số liệu người dùng đã nhập.
class SessionDraft {
  SessionDraft({
    required this.sessionId,
    required this.exercises,
    this.note = '',
    this.finishKey,
  });

  /// Nháp ban đầu từ kế hoạch: targetSets hiệp, điền sẵn số lần/tạ gợi ý.
  factory SessionDraft.fromSession(WorkoutSession s) => SessionDraft(
    sessionId: s.id,
    exercises: [
      for (final e in s.exercises)
        ExerciseEntry(
          exerciseId: e.exerciseId,
          sets: [
            for (var i = 0; i < e.targetSets; i++)
              SetEntry(
                reps: e.targetRepsMin == null || e.isDuration ? '' : '${e.targetRepsMin}',
                weight: e.targetWeightKg == null ? '' : kgText(e.targetWeightKg!),
                duration: e.targetDurationSeconds == null ? '' : '${e.targetDurationSeconds}',
              ),
          ],
        ),
    ],
  );

  factory SessionDraft.fromJson(Map<String, dynamic> j) => SessionDraft(
    sessionId: j['sessionId'] as String,
    note: j['note'] as String? ?? '',
    finishKey: j['finishKey'] as String?,
    exercises: [
      for (final e in (j['exercises'] as List)) ExerciseEntry.fromJson(e as Map<String, dynamic>),
    ],
  );

  final String sessionId;
  final List<ExerciseEntry> exercises;
  String note;

  /// Idempotency-Key của lần finish đang thử; giữ để thử lại sau lỗi mạng không tạo log đôi.
  String? finishKey;

  ExerciseEntry? entry(String exerciseId) {
    for (final e in exercises) {
      if (e.exerciseId == exerciseId) return e;
    }
    return null;
  }

  int get completedSets =>
      exercises.fold(0, (a, e) => a + e.sets.where((s) => s.done).length);

  Map<String, dynamic> toJson() => {
    'sessionId': sessionId,
    'note': note,
    'finishKey': finishKey,
    'exercises': [for (final e in exercises) e.toJson()],
  };

  /// Kiểm tra cục bộ; trả lỗi theo đường dẫn giống server (`exercises[0].sets[1].reps`).
  Map<String, String> validate(WorkoutSession session) {
    final errors = <String, String>{};
    for (var i = 0; i < session.exercises.length; i++) {
      final ex = session.exercises[i];
      final en = entry(ex.exerciseId);
      if (en == null) continue;
      for (var j = 0; j < en.sets.length; j++) {
        final s = en.sets[j];
        final path = 'exercises[$i].sets[$j]';
        if (!s.done) {
          // Hiệp chưa tick vẫn được gửi (completed=false): ô đã nhập thì phải là số hợp lệ, không gửi 0 ngầm.
          final raw = ex.isDuration ? s.duration.trim() : s.reps.trim();
          if (raw.isNotEmpty && int.tryParse(raw) == null) {
            errors['$path.${ex.isDuration ? 'durationSeconds' : 'reps'}'] =
                'Nhập số hợp lệ';
          }
          continue;
        }
        if (ex.isDuration) {
          final d = int.tryParse(s.duration.trim());
          if (d == null || d < 1) errors['$path.durationSeconds'] = 'Nhập thời lượng';
        } else {
          final r = int.tryParse(s.reps.trim());
          if (r == null || r < 0 || r > 1000) errors['$path.reps'] = 'Số lần 0–1000';
        }
        if (s.weight.trim().isNotEmpty) {
          final w = parseViDecimal(s.weight, maxDecimals: 2);
          if (w == null || w < 0 || w > 999.99) errors['$path.weightKg'] = 'Tạ 0–999,99 kg';
        }
      }
    }
    return errors;
  }

  /// Vị trí (bài trong session, hiệp trong nháp) của từng phần tử được gửi trong body finish,
  /// theo đúng thứ tự gửi: bài/hiệp bị bỏ qua không có mặt.
  List<({int exercise, List<int> sets})> _finishLayout(WorkoutSession session) {
    final out = <({int exercise, List<int> sets})>[];
    for (var i = 0; i < session.exercises.length; i++) {
      final ex = session.exercises[i];
      final en = entry(ex.exerciseId);
      if (en == null) continue;
      final sets = <int>[];
      for (var j = 0; j < en.sets.length; j++) {
        final s = en.sets[j];
        final blank = s.reps.trim().isEmpty && s.duration.trim().isEmpty;
        if (blank && !s.done) continue;
        sets.add(j);
      }
      if (sets.isNotEmpty) out.add((exercise: i, sets: sets));
    }
    return out;
  }

  /// Đổi field lỗi (errors[].field) của server (exercises[i].sets[k].x, chỉ số theo body đã gửi) về
  /// chỉ số bài/hiệp trên màn hình. Lỗi không gắn được vào ô nhập (vd. setNumber) rơi vào ô
  /// số lần/thời lượng của hiệp đó; field khác giữ nguyên.
  Map<String, String> mapServerErrors(
    WorkoutSession session,
    Map<String, String> server,
  ) {
    final layout = _finishLayout(session);
    final re = RegExp(r'^exercises\[(\d+)\](?:\.sets\[(\d+)\](?:\.(\w+))?)?$');
    final out = <String, String>{};
    for (final e in server.entries) {
      final m = re.firstMatch(e.key);
      if (m == null) {
        out[e.key] = e.value;
        continue;
      }
      final i = int.parse(m[1]!);
      if (i >= layout.length) {
        out[e.key] = e.value;
        continue;
      }
      final exIdx = layout[i].exercise;
      if (m[2] == null) {
        out['exercises[$exIdx]'] = e.value;
        continue;
      }
      final k = int.parse(m[2]!);
      if (k >= layout[i].sets.length) {
        out[e.key] = e.value;
        continue;
      }
      final setIdx = layout[i].sets[k];
      final path = 'exercises[$exIdx].sets[$setIdx]';
      var field = m[3];
      if (field != 'reps' && field != 'weightKg' && field != 'durationSeconds') {
        field = session.exercises[exIdx].isDuration ? 'durationSeconds' : 'reps';
      }
      out.putIfAbsent('$path.$field', () => e.value);
    }
    return out;
  }

  /// Body finish. Hiệp trống chưa tick bị bỏ; hiệp đã nhập mà chưa tick vẫn gửi với completed=false.
  Map<String, dynamic> toFinishBody(WorkoutSession session) {
    final out = <Map<String, dynamic>>[];
    for (final ex in session.exercises) {
      final en = entry(ex.exerciseId);
      if (en == null) continue;
      final sets = <Map<String, dynamic>>[];
      for (final s in en.sets) {
        final blank = s.reps.trim().isEmpty && s.duration.trim().isEmpty;
        if (blank && !s.done) continue;
        final n = sets.length + 1;
        sets.add({
          'setNumber': n,
          'reps': ex.isDuration ? null : int.tryParse(s.reps.trim()),
          'weightKg': parseViDecimal(s.weight, maxDecimals: 2),
          'durationSeconds': ex.isDuration ? int.tryParse(s.duration.trim()) : null,
          'completed': s.done,
        });
      }
      if (sets.isEmpty) continue;
      out.add({
        'exerciseId': ex.exerciseId,
        'sortOrder': ex.sortOrder,
        'completed': sets.every((s) => s['completed'] == true),
        'sets': sets,
      });
    }
    return {
      'note': note.trim().isEmpty ? null : note.trim(),
      'exercises': out,
    };
  }
}

/// Khóa ngẫu nhiên cho header `Idempotency-Key`.
String newIdempotencyKey([Random? random]) {
  final r = random ?? Random.secure();
  String hex(int n) =>
      List.generate(n, (_) => r.nextInt(16).toRadixString(16)).join();
  return '${hex(8)}-${hex(4)}-4${hex(3)}-a${hex(3)}-${hex(12)}';
}

abstract class SessionDraftStore {
  Future<SessionDraft?> load(String userId);
  Future<void> save(String userId, SessionDraft draft);
  Future<void> clear(String userId);
}

class SecureSessionDraftStore implements SessionDraftStore {
  final FlutterSecureStorage _storage = const FlutterSecureStorage();

  String _key(String userId) => 'workout_session_draft_$userId';

  @override
  Future<SessionDraft?> load(String userId) async {
    try {
      final text = await _storage.read(key: _key(userId));
      if (text == null) return null;
      return SessionDraft.fromJson(jsonDecode(text) as Map<String, dynamic>);
    } catch (_) {
      return null;
    }
  }

  @override
  Future<void> save(String userId, SessionDraft draft) async {
    try {
      await _storage.write(key: _key(userId), value: jsonEncode(draft.toJson()));
    } catch (_) {
      // Không lưu được nháp không được chặn buổi tập.
    }
  }

  @override
  Future<void> clear(String userId) async {
    try {
      await _storage.delete(key: _key(userId));
    } catch (_) {}
  }
}

final sessionDraftStoreProvider = Provider<SessionDraftStore>(
  (ref) => SecureSessionDraftStore(),
);
