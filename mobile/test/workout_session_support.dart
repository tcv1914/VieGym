import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/session/application/session_draft.dart';
import 'package:mobile/features/workout/session/data/session_api.dart';
import 'package:mobile/features/workout/session/data/session_models.dart';

/// Dùng chung cho các test buổi tập: fake API session + kho nháp trong bộ nhớ.
class SignedIn extends AuthController {
  @override
  Future<AuthState> build() async => const Authenticated(
    AuthUser(
      id: 'u1',
      email: 'a@example.com',
      fullName: 'A',
      role: 'USER',
      hasHealthProfile: false,
    ),
  );
}

Map<String, dynamic> sessionJson({
  String id = 'ss1',
  String status = 'IN_PROGRESS',
  String? pausedAt,
  int pausedSeconds = 0,
  String startedAt = '2026-12-15T10:00:00Z',
  String serverNow = '2026-12-15T10:10:00Z',
}) => {
  'id': id,
  'scheduleId': 's1',
  'status': status,
  'title': 'Push A',
  'startedAt': startedAt,
  'pausedAt': pausedAt,
  'totalPausedSeconds': pausedSeconds,
  'serverNow': serverNow,
  'exercises': [
    {
      'exerciseId': 'e1',
      'name': 'Bench Press',
      'nameVi': 'Đẩy ngực',
      'sortOrder': 1,
      'targetSets': 2,
      'targetRepsMin': 8,
      'targetRepsMax': 12,
      'targetDurationSeconds': null,
      'targetWeightKg': 40,
      'restSeconds': 90,
      'note': null,
      'movementPattern': 'HORIZONTAL_PUSH',
      'lastPerformance': {
        'date': '2026-12-10',
        'sets': [
          {'reps': 10, 'weightKg': 37.5},
        ],
      },
    },
  ],
};

Map<String, dynamic> finishedJson({Object? previous = 40}) => {
  'workoutLogId': 'l1',
  'title': 'Push A',
  'startedAt': '2026-12-15T10:00:00Z',
  'completedAt': '2026-12-15T10:52:00Z',
  'durationSeconds': 3120,
  'totalVolumeKg': 5400.0,
  'estimatedCaloriesKcal': 312.0,
  'completedSets': 15,
  'plannedSets': 16,
  'exercises': [
    {
      'exerciseId': 'e1',
      'name': 'Đẩy ngực (tên lúc ghi)',
      'sortOrder': 1,
      'exerciseVolumeKg': 1200.0,
      'completed': true,
      'sets': [
        {'setNumber': 1, 'reps': 10, 'weightKg': 40, 'durationSeconds': null, 'rpe': 7.5, 'completed': true},
        {'setNumber': 2, 'reps': 8, 'weightKg': 42.5, 'durationSeconds': null, 'rpe': null, 'completed': false},
      ],
    },
  ],
  'personalRecords': [
    {
      'exerciseId': 'e1',
      'exerciseName': 'Đẩy ngực',
      'type': 'MAX_WEIGHT',
      'value': 42.5,
      'previousValue': previous,
      'isNew': true,
    },
  ],
};

class FakeSessionApi implements SessionApi {
  FakeSessionApi({this.activeSession});

  WorkoutSession? activeSession;
  final calls = <String>[];
  final keys = <String>[];
  Map<String, dynamic>? finishBody;
  Object? startError;
  Object? finishError;

  @override
  Future<WorkoutSession?> active() async {
    calls.add('active');
    return activeSession;
  }

  @override
  Future<WorkoutSession> detail(String id) async => WorkoutSession.fromJson(sessionJson(id: id));

  @override
  Future<WorkoutSession> start(String scheduleId, String idempotencyKey) async {
    calls.add('start:$scheduleId');
    keys.add(idempotencyKey);
    if (startError != null) throw startError!;
    activeSession = WorkoutSession.fromJson(sessionJson());
    return activeSession!;
  }

  @override
  Future<WorkoutSession> pause(String id) async {
    calls.add('pause');
    return activeSession = WorkoutSession.fromJson(
      sessionJson(status: 'PAUSED', pausedAt: '2026-12-15T10:10:00Z'),
    );
  }

  @override
  Future<WorkoutSession> resume(String id) async {
    calls.add('resume');
    return activeSession = WorkoutSession.fromJson(
      sessionJson(pausedSeconds: 60, serverNow: '2026-12-15T10:11:00Z'),
    );
  }

  @override
  Future<LogDetail> finish(String id, Map<String, dynamic> body, String key) async {
    calls.add('finish');
    keys.add(key);
    finishBody = body;
    if (finishError != null) {
      final e = finishError!;
      finishError = null;
      throw e;
    }
    activeSession = null;
    return LogDetail.fromJson(finishedJson());
  }

  @override
  Future<void> discard(String id, {String? reason}) async {
    calls.add('discard');
    activeSession = null;
  }
}

class MemoryDraftStore implements SessionDraftStore {
  final data = <String, SessionDraft>{};

  @override
  Future<SessionDraft?> load(String userId) async => data[userId];

  @override
  Future<void> save(String userId, SessionDraft draft) async =>
      data[userId] = SessionDraft.fromJson(draft.toJson());

  @override
  Future<void> clear(String userId) async => data.remove(userId);
}

ApiException apiError(int status, String code, {Map<String, dynamic> details = const {}}) =>
    ApiException('Lỗi $code', statusCode: status, code: code, details: details);

