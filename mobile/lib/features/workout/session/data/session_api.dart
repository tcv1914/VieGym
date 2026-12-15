import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';
import '../../log/data/log_models.dart';
import 'session_models.dart';

/// /api/v1/workout-sessions (API_specs §4, docs/53 D4–D5). Start/finish gửi
/// `Idempotency-Key`: gửi lại cùng key trả kết quả cũ nên được phép thử lại khi mất mạng.
class SessionApi {
  SessionApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/workout-sessions';

  String _p(String id, String action) =>
      '$_base/${Uri.encodeComponent(id)}/$action';

  /// Buổi đang tập hoặc tạm dừng; null nếu không có.
  Future<WorkoutSession?> active() async {
    final json = await _auth.authorizedRequest('GET', '$_base/active');
    return json == null ? null : WorkoutSession.fromJson(json);
  }

  Future<WorkoutSession> detail(String id) async => WorkoutSession.fromJson(
    (await _auth.authorizedRequest('GET', '$_base/${Uri.encodeComponent(id)}'))!,
  );

  /// 409 ACTIVE_SESSION_EXISTS kèm `details.activeSessionId` nếu đang có buổi khác.
  Future<WorkoutSession> start(String scheduleId, String idempotencyKey) async =>
      WorkoutSession.fromJson(
        (await _auth.authorizedRequest(
          'POST',
          _p(scheduleId, 'start'),
          headers: {'Idempotency-Key': idempotencyKey},
        ))!,
      );

  Future<WorkoutSession> pause(String id) async => WorkoutSession.fromJson(
    (await _auth.authorizedRequest('POST', _p(id, 'pause')))!,
  );

  Future<WorkoutSession> resume(String id) async => WorkoutSession.fromJson(
    (await _auth.authorizedRequest('POST', _p(id, 'resume')))!,
  );

  /// 201 → chi tiết buổi tập đã lưu.
  Future<LogDetail> finish(
    String id,
    Map<String, dynamic> body,
    String idempotencyKey,
  ) async => LogDetail.fromJson(
    (await _auth.authorizedRequest(
      'POST',
      _p(id, 'finish'),
      body: body,
      headers: {'Idempotency-Key': idempotencyKey},
    ))!,
  );

  Future<void> discard(String id, {String? reason}) async {
    await _auth.authorizedRequest(
      'POST',
      _p(id, 'discard'),
      body: {'reason': ?reason},
    );
  }
}

final sessionApiProvider = Provider<SessionApi>(
  (ref) => SessionApi(ref.watch(authRepositoryProvider)),
);
