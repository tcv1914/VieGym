/// Buổi tập trực tiếp (docs/53 §3). Thời gian dựa vào giờ server: `serverNow` lúc nhận
/// được so với đồng hồ máy cho ra độ lệch, nên đổi giờ máy không làm sai đồng hồ buổi tập.
enum SessionStatus {
  inProgress('IN_PROGRESS'),
  paused('PAUSED'),
  completed('COMPLETED'),
  discarded('DISCARDED');

  const SessionStatus(this.code);
  final String code;

  static SessionStatus parse(String code) =>
      values.firstWhere((s) => s.code == code, orElse: () => inProgress);
}

class LastPerformance {
  const LastPerformance({this.date, required this.sets});

  factory LastPerformance.fromJson(Map<String, dynamic> json) =>
      LastPerformance(
        date: json['date'] as String?,
        sets: [
          for (final s in (json['sets'] as List? ?? const []))
            (
              reps: ((s as Map)['reps'] as num?)?.toInt(),
              weightKg: (s['weightKg'] as num?)?.toDouble(),
            ),
        ],
      );

  final String? date;
  final List<({int? reps, double? weightKg})> sets;
}

class SessionExercise {
  const SessionExercise({
    required this.exerciseId,
    required this.name,
    this.nameVi,
    required this.sortOrder,
    required this.targetSets,
    this.targetRepsMin,
    this.targetRepsMax,
    this.targetDurationSeconds,
    this.targetWeightKg,
    this.restSeconds = 60,
    this.note,
    this.movementPattern,
    this.lastPerformance,
    this.thumbnailUrl,
  });

  factory SessionExercise.fromJson(Map<String, dynamic> json) =>
      SessionExercise(
        exerciseId: json['exerciseId'] as String,
        name: json['name'] as String,
        nameVi: json['nameVi'] as String?,
        sortOrder: json['sortOrder'] as int,
        targetSets: (json['targetSets'] as num?)?.toInt() ?? 1,
        targetRepsMin: (json['targetRepsMin'] as num?)?.toInt(),
        targetRepsMax: (json['targetRepsMax'] as num?)?.toInt(),
        targetDurationSeconds: (json['targetDurationSeconds'] as num?)?.toInt(),
        targetWeightKg: (json['targetWeightKg'] as num?)?.toDouble(),
        restSeconds: (json['restSeconds'] as num?)?.toInt() ?? 60,
        note: json['note'] as String?,
        movementPattern: json['movementPattern'] as String?,
        lastPerformance: json['lastPerformance'] is Map<String, dynamic>
            ? LastPerformance.fromJson(
                json['lastPerformance'] as Map<String, dynamic>,
              )
            : null,
        thumbnailUrl: json['thumbnailUrl'] as String?,
      );

  final String exerciseId;
  final String? thumbnailUrl;
  final String name;
  final String? nameVi;
  final int sortOrder;
  final int targetSets;
  final int? targetRepsMin;
  final int? targetRepsMax;
  final int? targetDurationSeconds;
  final double? targetWeightKg;
  final int restSeconds;
  final String? note;
  final String? movementPattern;
  final LastPerformance? lastPerformance;

  String get displayName => nameVi ?? name;
  bool get isDuration => targetDurationSeconds != null;
}

class WorkoutSession {
  WorkoutSession({
    required this.id,
    this.scheduleId,
    required this.status,
    required this.title,
    required this.startedAt,
    this.pausedAt,
    this.totalPausedSeconds = 0,
    required this.serverNow,
    required this.exercises,
    DateTime? receivedAt,
  }) : receivedAt = receivedAt ?? DateTime.now();

  factory WorkoutSession.fromJson(Map<String, dynamic> json) => WorkoutSession(
    id: json['id'] as String,
    scheduleId: json['scheduleId'] as String?,
    status: SessionStatus.parse(json['status'] as String),
    title: (json['title'] ?? 'Buổi tập') as String,
    startedAt: DateTime.parse(json['startedAt'] as String),
    pausedAt: json['pausedAt'] == null
        ? null
        : DateTime.parse(json['pausedAt'] as String),
    totalPausedSeconds: (json['totalPausedSeconds'] as num?)?.toInt() ?? 0,
    serverNow: DateTime.parse(json['serverNow'] as String),
    exercises: [
      for (final e in (json['exercises'] as List? ?? const []))
        SessionExercise.fromJson(e as Map<String, dynamic>),
    ],
  );

  final String id;
  final String? scheduleId;
  final SessionStatus status;
  final String title;
  final DateTime startedAt;
  final DateTime? pausedAt;
  final int totalPausedSeconds;
  final DateTime serverNow;
  final List<SessionExercise> exercises;

  /// Giờ máy lúc nhận phản hồi, để quy đổi giờ server.
  final DateTime receivedAt;

  bool get isPaused => status == SessionStatus.paused;
  bool get isActive =>
      status == SessionStatus.inProgress || status == SessionStatus.paused;

  /// Giờ server ước tính tại [now] (giờ máy).
  DateTime serverTimeAt(DateTime now) =>
      serverNow.add(now.difference(receivedAt));

  /// Thời gian tập thực (không tính lúc tạm dừng); đang tạm dừng thì đứng yên.
  int elapsedSeconds(DateTime now) {
    final end = pausedAt ?? serverTimeAt(now);
    final s = end.difference(startedAt).inSeconds - totalPausedSeconds;
    return s < 0 ? 0 : s;
  }
}
