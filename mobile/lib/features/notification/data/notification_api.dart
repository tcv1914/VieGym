import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/data/auth_repository.dart';
import 'notification_models.dart';

/// /api/v1/notifications (API_specs §9, docs/54 §3). Thông báo chỉ in-app/local, không push server.
class NotificationApi {
  NotificationApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/notifications';

  Future<NotificationPage> list({
    int page = 0,
    int size = 30,
    String? status,
    String? type,
  }) async => NotificationPage.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '$_base?page=$page&size=$size'
      '${status == null ? '' : '&status=$status'}'
      '${type == null ? '' : '&type=$type'}',
    ))!,
  );

  Future<AppNotification> read(String id) async => AppNotification.fromJson(
    (await _auth.authorizedRequest(
      'POST',
      '$_base/${Uri.encodeComponent(id)}/read',
    ))!,
  );

  /// Trả số chưa đọc authoritative sau khi đánh dấu.
  Future<int> readAll() async {
    final json = (await _auth.authorizedRequest('POST', '$_base/read-all'))!;
    return (json['unreadCount'] as num?)?.toInt() ?? 0;
  }

  Future<void> delete(String id) async {
    await _auth.authorizedRequest(
      'DELETE',
      '$_base/${Uri.encodeComponent(id)}',
    );
  }

  Future<NotificationPrefs> preferences() async =>
      NotificationPrefs.fromJson(
        (await _auth.authorizedRequest('GET', '$_base/preferences'))!,
      );

  Future<NotificationPrefs> savePreferences(NotificationPrefs prefs) async =>
      NotificationPrefs.fromJson(
        (await _auth.authorizedRequest(
          'PUT',
          '$_base/preferences',
          body: prefs.toJson(),
        ))!,
      );
}

final notificationApiProvider = Provider<NotificationApi>(
  (ref) => NotificationApi(ref.watch(authRepositoryProvider)),
);
