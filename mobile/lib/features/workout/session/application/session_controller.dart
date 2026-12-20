import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/application/auth_controller.dart';
import '../../log/data/log_models.dart';
import '../data/session_api.dart';
import '../data/session_models.dart';
import 'session_draft.dart';

/// Buổi tập đang diễn ra trên màn hình: session của server + số liệu người dùng nhập.
class LiveState {
  const LiveState({
    required this.session,
    required this.draft,
    this.restEndsAt,
    this.restTotal = 0,
  });

  final WorkoutSession session;
  final SessionDraft draft;

  /// Giờ máy khi hết nghỉ; null = không đang nghỉ.
  final DateTime? restEndsAt;
  final int restTotal;

  LiveState copy({
    WorkoutSession? session,
    DateTime? restEndsAt,
    int? restTotal,
    bool clearRest = false,
  }) => LiveState(
    session: session ?? this.session,
    draft: draft,
    restEndsAt: clearRest ? null : (restEndsAt ?? this.restEndsAt),
    restTotal: clearRest ? 0 : (restTotal ?? this.restTotal),
  );
}

class LiveSessionController extends Notifier<LiveState?> {
  @override
  LiveState? build() => null;

  /// true nếu lần [restore] gần nhất không thấy buổi trên server và đã xóa một nháp cục bộ.
  bool droppedExpiredDraft = false;

  SessionApi get _api => ref.read(sessionApiProvider);
  SessionDraftStore get _store => ref.read(sessionDraftStoreProvider);

  String? get _userId {
    final auth = ref.read(authControllerProvider).value;
    return auth is Authenticated ? auth.user.id : null;
  }

  Future<void> _persist() async {
    final s = state, uid = _userId;
    if (s != null && uid != null) await _store.save(uid, s.draft);
  }

  /// Bắt đầu buổi từ lịch PLANNED. Lỗi (kể cả ACTIVE_SESSION_EXISTS) ném ra cho màn hình xử lý.
  Future<void> start(String scheduleId) async {
    final session = await _api.start(scheduleId, newIdempotencyKey());
    await _adopt(session, restoreDraft: false);
  }

  /// Nhận một session đã có (từ server); khôi phục nháp cục bộ nếu cùng session.
  Future<void> adopt(WorkoutSession session) =>
      _adopt(session, restoreDraft: true);

  Future<void> _adopt(WorkoutSession session, {required bool restoreDraft}) async {
    final uid = _userId;
    SessionDraft? draft;
    if (restoreDraft && uid != null) {
      final saved = await _store.load(uid);
      if (saved != null && saved.sessionId == session.id) draft = saved;
    }
    state = LiveState(
      session: session,
      draft: draft ?? SessionDraft.fromSession(session),
    );
    await _persist();
  }

  /// Mở app: hỏi server có buổi đang tập không. true = đã nạp vào [state].
  Future<bool> restore() async {
    droppedExpiredDraft = false;
    final session = await _api.active();
    if (session == null) {
      final uid = _userId;
      if (uid != null) {
        // Có nháp mà server không còn buổi (hết hạn ân hạn 4 giờ hoặc đã đóng): báo cho UI.
        droppedExpiredDraft = await _store.load(uid) != null;
        await _store.clear(uid);
      }
      state = null;
      return false;
    }
    if (state?.session.id == session.id) {
      state = state!.copy(session: session);
      return true;
    }
    await _adopt(session, restoreDraft: true);
    return true;
  }

  void edit(void Function(SessionDraft d) change) {
    final s = state;
    if (s == null) return;
    change(s.draft);
    s.draft.finishKey = null;
    state = s.copy();
    _persist();
  }

  /// Tick hiệp: nếu vừa hoàn thành thì bật đồng hồ nghỉ theo `restSeconds` của bài.
  void toggleSet(String exerciseId, int index) {
    final s = state;
    if (s == null) return;
    final entry = s.draft.entry(exerciseId);
    if (entry == null || index >= entry.sets.length) return;
    final set = entry.sets[index];
    set.done = !set.done;
    s.draft.finishKey = null;
    final ex = s.session.exercises.firstWhere((e) => e.exerciseId == exerciseId);
    final lastSet = index == entry.sets.length - 1;
    if (set.done && ex.restSeconds > 0 && !lastSet) {
      state = s.copy(
        restEndsAt: DateTime.now().add(Duration(seconds: ex.restSeconds)),
        restTotal: ex.restSeconds,
      );
    } else {
      state = s.copy();
    }
    _persist();
  }

  void addRest(int seconds) {
    final s = state;
    if (s?.restEndsAt == null) return;
    state = s!.copy(
      restEndsAt: s.restEndsAt!.add(Duration(seconds: seconds)),
      restTotal: s.restTotal + seconds,
    );
  }

  void skipRest() {
    final s = state;
    if (s != null) state = s.copy(clearRest: true);
  }

  Future<void> pause() async {
    final s = state;
    if (s == null) return;
    final session = await _api.pause(s.session.id);
    state = s.copy(session: session, clearRest: true);
  }

  Future<void> resume() async {
    final s = state;
    if (s == null) return;
    state = s.copy(session: await _api.resume(s.session.id));
  }

  /// Gửi kết quả. Giữ nguyên nháp + Idempotency-Key khi lỗi để thử lại an toàn.
  Future<LogDetail> finish() async {
    final s = state!;
    final key = s.draft.finishKey ??= newIdempotencyKey();
    await _persist();
    final log = await _api.finish(
      s.session.id,
      s.draft.toFinishBody(s.session),
      key,
    );
    await _clear();
    return log;
  }

  Future<void> discard({String? reason}) async {
    final s = state;
    if (s == null) return;
    await _api.discard(s.session.id, reason: reason);
    await _clear();
  }

  /// Server báo session không còn (404/409): bỏ trạng thái cục bộ.
  Future<void> dropLocal() => _clear();

  Future<void> _clear() async {
    final uid = _userId;
    state = null;
    if (uid != null) await _store.clear(uid);
  }
}

final liveSessionProvider =
    NotifierProvider<LiveSessionController, LiveState?>(LiveSessionController.new);
