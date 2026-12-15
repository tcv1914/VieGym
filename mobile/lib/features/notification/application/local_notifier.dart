import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/timezone.dart' as tz;

import '../data/notification_models.dart';

/// Lớp bọc thông báo hệ điều hành (docs/54 D5) để test dùng bản giả.
abstract class LocalNotifier {
  /// Xin quyền (Android 13+ POST_NOTIFICATIONS). Trả true nếu được phép.
  Future<bool> requestPermission();

  Future<void> schedule({
    required int id,
    required String title,
    required String body,
    required DateTime at,
    String? payload,
  });

  Future<void> cancel(int id);
}

/// Mã số ổn định (FNV-1a 31 bit) của id UUID để đặt/hủy đúng một nhắc.
int localNotificationId(String id) {
  var h = 0x811c9dc5;
  for (final c in id.codeUnits) {
    h = ((h ^ c) * 0x01000193) & 0x7fffffff;
  }
  return h;
}

/// Đồng bộ nhắc cục bộ với danh sách server: SCHEDULED + giờ tương lai → đặt lịch;
/// đã đọc/hủy/lỗi → hủy. Idempotent (cùng id thì ghi đè).
Future<void> syncLocalNotifications(
  LocalNotifier notifier,
  Iterable<AppNotification> items, {
  DateTime? now,
}) async {
  final t = now ?? DateTime.now();
  if (notifier is PluginLocalNotifier) {
    await notifier.removeObsolete({
      for (final item in items)
        if (item.status == 'SCHEDULED') localNotificationId(item.id),
    });
  }
  for (final n in items) {
    final at = n.scheduledAt;
    final id = localNotificationId(n.id);
    try {
      if (n.status == 'SCHEDULED' && at != null && at.isAfter(t)) {
        await notifier.schedule(
          id: id,
          title: n.title,
          body: n.content,
          at: at,
          payload: n.route,
        );
      } else if (n.status != 'SCHEDULED') {
        await notifier.cancel(id);
      }
    } catch (_) {
      // Không đặt được nhắc hệ thống không được làm hỏng danh sách trong app.
    }
  }
}

class PluginLocalNotifier implements LocalNotifier {
  Future<void> removeObsolete(Set<int> active) async {
    if (!await _ensureInit()) return;
    try {
      for (final request in await _plugin.pendingNotificationRequests()) {
        if (!active.contains(request.id)) await cancel(request.id);
      }
    } catch (_) {
      // Thiết bị không hỗ trợ truy vấn lịch nhắc.
    }
  }

  final _plugin = FlutterLocalNotificationsPlugin();
  Future<bool>? _init;

  Future<bool> _ensureInit() => _init ??= () async {
    try {
      await _plugin.initialize(
        settings: const InitializationSettings(
          android: AndroidInitializationSettings('@mipmap/ic_launcher'),
          iOS: DarwinInitializationSettings(requestAlertPermission: false,
              requestBadgePermission: false, requestSoundPermission: false),
        ),
      );
      return true;
    } catch (e) {
      debugPrint('Local notifications unavailable: $e');
      return false;
    }
  }();

  @override
  Future<bool> requestPermission() async {
    if (!await _ensureInit()) return false;
    try {
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      final ios = _plugin.resolvePlatformSpecificImplementation<IOSFlutterLocalNotificationsPlugin>();
      return await android?.requestNotificationsPermission() ??
          await ios?.requestPermissions(alert: true, badge: true, sound: true) ?? true;
    } catch (_) {
      return false;
    }
  }

  @override
  Future<void> schedule({
    required int id,
    required String title,
    required String body,
    required DateTime at,
    String? payload,
  }) async {
    if (!await _ensureInit()) return;
    await _plugin.zonedSchedule(
      id: id,
      title: title,
      body: body,
      // Thời điểm tuyệt đối: múi giờ hiển thị không ảnh hưởng.
      scheduledDate: tz.TZDateTime.from(at, tz.UTC),
      notificationDetails: const NotificationDetails(
        android: AndroidNotificationDetails(
          'viegym_reminders',
          'Nhắc nhở VieGym',
          channelDescription: 'Nhắc tập luyện, uống nước và tiến độ',
          importance: Importance.high,
          priority: Priority.high,
        ),
      ),
      androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
      payload: payload,
    );
  }

  @override
  Future<void> cancel(int id) async {
    if (!await _ensureInit()) return;
    await _plugin.cancel(id: id);
  }
}

final localNotifierProvider = Provider<LocalNotifier>(
  (ref) => PluginLocalNotifier(),
);
