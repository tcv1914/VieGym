import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/ai/consent/data/consent_api.dart';
import 'package:mobile/features/ai/data/ai_api.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/auth/data/auth_repository.dart';
import 'package:mobile/features/notification/application/local_notifier.dart';
import 'package:mobile/features/notification/application/notification_providers.dart';

class _Auth extends AuthController {
  @override
  Future<AuthState> build() async => Authenticated(
    AuthUser(
      id: 'u',
      email: 'u@example.com',
      fullName: 'An',
      role: 'USER',
      hasHealthProfile: true,
    ),
  );
}

class _Server extends Fake implements AuthRepository {
  final calls = <String>[];
  Object? lastBody;
  Map<String, String>? lastHeaders;

  @override
  Future<Map<String, dynamic>?> authorizedRequest(
    String method,
    String path, {
    Object? body,
    Duration timeout = const Duration(seconds: 30),
    Map<String, String>? headers,
  }) async {
    calls.add('$method $path');
    lastBody = body;
    lastHeaders = headers;
    if (path == '/api/v1/ai/consent') {
      return {'mode': 'DISABLED', 'consentVersion': 'v1.0'};
    }
    if (path == '/api/v1/ai/conversations/c/messages') {
      return {
        'mode': 'GENERAL_KNOWLEDGE',
        'userMessage': {'id': 'm', 'role': 'USER', 'content': 'Xin chào'},
        'assistantMessage': {
          'id': 'a',
          'role': 'ASSISTANT',
          'content': 'Chào bạn',
        },
      };
    }
    if (path == '/api/v1/notifications/read-all') {
      return {'updatedCount': 1, 'unreadCount': 0};
    }
    if (path.startsWith('/api/v1/notifications?')) {
      return {
        'page': 0,
        'unreadCount': 1,
        'items': [
          {'id': 'sent', 'type': 'HYDRATION', 'status': 'SENT'},
          {
            'id': 'future',
            'type': 'WORKOUT_REMINDER',
            'status': 'SCHEDULED',
            'scheduledAt': DateTime.now()
                .add(const Duration(hours: 1))
                .toIso8601String(),
            'payload': {'route': '/workout/schedule/day'},
          },
        ],
      };
    }
    throw StateError('Unexpected request: $method $path');
  }
}

class _Local implements LocalNotifier {
  final scheduled = <int, String?>{};
  final cancelled = <int>[];
  int permissions = 0;

  @override
  Future<bool> requestPermission() async {
    permissions++;
    return true;
  }

  @override
  Future<void> schedule({
    required int id,
    required String title,
    required String body,
    required DateTime at,
    String? payload,
  }) async {
    scheduled[id] = payload;
  }

  @override
  Future<void> cancel(int id) async {
    cancelled.add(id);
    scheduled.remove(id);
  }
}

void main() {
  test(
    'Đọc hết chỉ tác động lên tin đã gửi, giữ lịch nhắc và đường dẫn',
    () async {
      final server = _Server();
      final local = _Local();
      final container = ProviderContainer(
        overrides: [
          authControllerProvider.overrideWith(_Auth.new),
          authRepositoryProvider.overrideWithValue(server),
          localNotifierProvider.overrideWithValue(local),
        ],
      );
      addTearDown(container.dispose);
      await container.read(authControllerProvider.future);
      final inbox = await container.read(notificationsProvider.future);
      expect(inbox.items.single.id, 'sent');
      expect(inbox.unreadCount, 1);
      await container.read(notificationsProvider.notifier).readAll();
      expect(container.read(unreadNotificationCountProvider), 0);
      expect(
        container.read(notificationsProvider).requireValue.items.single.isRead,
        isTrue,
      );
      expect(local.permissions, 1);
      expect(local.cancelled, isNot(contains(localNotificationId('future'))));
      expect(
        local.scheduled[localNotificationId('future')],
        '/workout/schedule/day',
      );
    },
  );

  test(
    'Tắt cá nhân hóa và gửi tin kèm mã chống trùng theo API hội thoại',
    () async {
      final server = _Server();
      final saved = await ConsentApi(server).put(
        enabled: false,
        consentVersion: 'v1.0',
        source: ConsentSource.settings,
      );
      expect(saved.enabled, isFalse);
      expect(server.calls.single, 'PUT /api/v1/ai/consent');
      expect(server.lastBody, {
        'mode': 'DISABLED',
        'source': 'SETTINGS',
        'consentVersion': 'v1.0',
      });
      const key = '5dd59946-7324-4c3a-b45d-96db8ea3a206';
      final result = await AiApi(server).sendMessage(
        conversationId: 'c',
        content: 'Xin chào',
        clientRequestId: key,
      );
      expect(server.calls.last, 'POST /api/v1/ai/conversations/c/messages');
      expect(server.lastBody, {'content': 'Xin chào'});
      expect(server.lastHeaders?['Idempotency-Key'], key);
      expect(result.userMessage.clientRequestId, key);
      expect(result.mode, 'GENERAL_KNOWLEDGE');
    },
  );
}
