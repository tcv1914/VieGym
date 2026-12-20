import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/data/auth_models.dart';
import '../../auth/application/auth_controller.dart';
import '../data/notification_api.dart';
import '../data/notification_models.dart';
import 'local_notifier.dart';

class NotificationsState {
  const NotificationsState({this.items = const [], this.unreadCount = 0});

  final List<AppNotification> items;
  final int unreadCount;
}

/// Trung tâm thông báo của user đang đăng nhập (MH41). Tải lại khi đổi tài khoản; sau mỗi lần
/// tải đồng bộ nhắc cục bộ của hệ điều hành. Server là nguồn đúng cho số chưa đọc.
class NotificationsController extends AsyncNotifier<NotificationsState> {
  bool _askedPermission = false;

  NotificationApi get _api => ref.read(notificationApiProvider);
  LocalNotifier get _local => ref.read(localNotifierProvider);

  @override
  Future<NotificationsState> build() async {
    final auth = ref.watch(authControllerProvider).value;
    if (auth is! Authenticated) {
      await syncLocalNotifications(_local, const []);
      return const NotificationsState();
    }
    final page = await _api.list();
    final result = NotificationsState(
      items: page.items.where((n) => n.status != 'SCHEDULED').toList(),
      unreadCount: page.unreadCount,
    );
    _syncLocal(page.items);
    return result;
  }

  Future<void> _syncLocal(List<AppNotification> items) async {
    final now = DateTime.now();
    final hasUpcoming = items.any(
      (n) =>
          n.status == 'SCHEDULED' &&
          n.scheduledAt != null &&
          n.scheduledAt!.isAfter(now),
    );
    if (hasUpcoming && !_askedPermission) {
      _askedPermission = true;
      try {
        await _local.requestPermission();
      } catch (_) {
        // Không có quyền thì vẫn dùng được trung tâm thông báo trong app.
      }
    }
    await syncLocalNotifications(_local, items, now: now);
  }

  Future<void> reload() async {
    state = await AsyncValue.guard(() async {
      final page = await _api.list();
      _syncLocal(page.items);
      return NotificationsState(
        items: page.items.where((n) => n.status != 'SCHEDULED').toList(),
        unreadCount: page.unreadCount,
      );
    });
  }

  Future<void> markRead(String id) async {
    final current = state.value;
    if (current == null) return;
    final index = current.items.indexWhere((n) => n.id == id);
    if (index < 0 || current.items[index].status != 'SENT') return;
    final updated = await _api.read(id);
    final latest = state.value ?? current;
    final items = [
      for (final n in latest.items) n.id == id ? updated : n,
    ];
    state = AsyncData(
      NotificationsState(
        items: items,
        unreadCount: latest.unreadCount > 0 ? latest.unreadCount - 1 : 0,
      ),
    );
    await _cancelLocal(id);
  }

  Future<void> readAll() async {
    final current = state.value;
    if (current == null) return;
    final unread = await _api.readAll();
    final now = DateTime.now();
    final latest = state.value ?? current;
    state = AsyncData(
      NotificationsState(
        items: [for (final n in latest.items) n.status == 'SENT' ? n.markRead(now) : n],
        unreadCount: unread,
      ),
    );
    for (final n in current.items) {
      if (n.status == 'SENT') await _cancelLocal(n.id);
    }
  }

  Future<void> delete(String id) async {
    await deleteRemote(id);
    forget(id);
  }

  /// Chỉ gọi API xóa (dùng cho confirmDismiss: xóa thành công mới cho thẻ trượt đi).
  Future<void> deleteRemote(String id) async {
    await _api.delete(id);
    await _cancelLocal(id);
  }

  /// Bỏ thông báo khỏi danh sách trong app (sau khi server đã xóa).
  void forget(String id) {
    final latest = state.value;
    if (latest == null) return;
    final removed = latest.items.where((n) => n.id == id).firstOrNull;
    if (removed == null) return;
    state = AsyncData(
      NotificationsState(
        items: [for (final n in latest.items) if (n.id != id) n],
        unreadCount: removed.status == 'SENT' && latest.unreadCount > 0
            ? latest.unreadCount - 1
            : latest.unreadCount,
      ),
    );
  }

  Future<void> _cancelLocal(String id) async {
    try {
      await _local.cancel(localNotificationId(id));
    } catch (_) {}
  }
}

final notificationsProvider =
    AsyncNotifierProvider<NotificationsController, NotificationsState>(
      NotificationsController.new,
    );

/// Số chưa đọc cho huy hiệu chuông; 0 khi chưa tải được (không chặn dashboard).
final unreadNotificationCountProvider = Provider<int>(
  (ref) => ref.watch(notificationsProvider).value?.unreadCount ?? 0,
);

final notificationPrefsProvider =
    FutureProvider.autoDispose<NotificationPrefs>((ref) {
      final auth = ref.watch(authControllerProvider).value;
      if (auth is! Authenticated) throw const SessionExpiredException();
      return ref.read(notificationApiProvider).preferences();
    });
