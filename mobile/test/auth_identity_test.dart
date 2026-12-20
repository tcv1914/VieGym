import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_api.dart';
import 'package:mobile/features/auth/data/auth_repository.dart';
import 'package:mobile/features/auth/data/token_store.dart';
import 'package:mobile/features/auth/presentation/account_security_page.dart';
import 'package:mobile/features/auth/presentation/login_page.dart';

import 'auth_repository_test.dart' show MemoryTokenStore;

const _user = {
  'id': '11111111-1111-1111-1111-111111111111',
  'email': 'an@example.com',
  'displayName': 'An',
  'role': 'USER',
  'status': 'ACTIVE',
  'authProvider': 'LOCAL',
  'onboarding': {'healthProfileCompleted': false, 'equipmentCompleted': false},
};

/// Backend giả theo API_specs.md §2.
class IdentityBackend {
  final calls = <String>[];
  final bodies = <String, Map<String, dynamic>>{};
  final authHeaders = <String, String?>{};

  bool adminLogin = false;
  bool pendingLogin = false;
  bool logoutFails = false;
  bool resendCooldown = false;
  bool wrongCurrentPassword = false;

  http.Response _json(int status, Object? body, {Map<String, String>? headers}) =>
      http.Response(body == null ? '' : jsonEncode(body), status, headers: {
        'content-type': 'application/json; charset=utf-8',
        ...?headers,
      });

  Map<String, Object?> _challenge(String purpose) => {
        'challengeId': 'ch-1',
        'maskedDestination': 'a***@example.com',
        'purpose': purpose,
        'expiresAt': DateTime.now().add(const Duration(minutes: 10)).toUtc().toIso8601String(),
        'resendAvailableAt':
            DateTime.now().add(const Duration(seconds: 60)).toUtc().toIso8601String(),
      };

  Map<String, Object?> get _session => {
        'accessToken': 'access-1',
        'refreshToken': 'refresh-1',
        'tokenType': 'Bearer',
        'audience': 'MOBILE_USER',
        'expiresIn': 900,
        'user': _user,
      };

  late final client = MockClient((request) async {
    final path = request.url.path.replaceFirst('/api/v1', '');
    calls.add(path);
    authHeaders[path] = request.headers['Authorization'];
    final body = request.body.isEmpty
        ? <String, dynamic>{}
        : jsonDecode(request.body) as Map<String, dynamic>;
    bodies[path] = body;
    Map<String, Object?> ok(Object? data) => {'success': true, 'data': data};
    switch (path) {
      case '/auth/register':
        return _json(201, ok(_challenge('REGISTER')));
      case '/auth/otp/verify':
        if (body['code'] != '123456') {
          return _json(400, {'code': 'OTP_INVALID', 'message': 'Mã không đúng'});
        }
        return body['purpose'] == 'REGISTER'
            ? _json(200, ok({'verified': true, 'purpose': 'REGISTER', 'session': _session}))
            : _json(200, ok({
                'verified': true,
                'purpose': 'PASSWORD_RESET',
                'session': null,
                'resetProof': 'rp_once_1',
              }));
      case '/auth/otp/resend':
        return resendCooldown
            ? _json(429, {'code': 'OTP_COOLDOWN', 'message': 'Chờ'},
                headers: {'retry-after': '42'})
            : _json(200, ok(_challenge(body['purpose'] as String)));
      case '/auth/login':
        if (adminLogin) {
          return _json(403, {'code': 'ADMIN_WEB_ONLY', 'message': 'Admin web only (server)'});
        }
        if (body['password'] != 'Matkhau123') {
          return _json(401, {'code': 'INVALID_CREDENTIALS', 'message': 'sai (server)'});
        }
        if (pendingLogin) {
          return _json(403, {
            'success': false,
            'code': 'ACCOUNT_PENDING',
            'message': 'Tài khoản chưa xác thực',
            'data': {'challenge': _challenge('REGISTER')},
          });
        }
        return _json(200, ok(_session));
      case '/auth/password/forgot':
        return _json(200, ok(_challenge('PASSWORD_RESET')));
      case '/auth/password/reset':
        return _json(200, ok(null));
      case '/auth/password/change':
        return wrongCurrentPassword
            ? _json(400, {
                'success': false,
                'code': 'VALIDATION_ERROR',
                'message': 'Dữ liệu không hợp lệ',
                'errors': [
                  {'field': 'currentPassword', 'code': 'INVALID', 'message': 'Mật khẩu hiện tại không đúng'}
                ],
              })
            : _json(200, ok(null));
      case '/auth/logout':
        return logoutFails ? _json(500, {'message': 'boom'}) : _json(200, ok(null));
    }
    return _json(404, null);
  });
}

class _Harness {
  _Harness(this.backend, this.store);
  final IdentityBackend backend;
  final MemoryTokenStore store;

  ProviderScope app({Widget? home}) => ProviderScope(
        overrides: [
          httpClientProvider.overrideWithValue(backend.client),
          tokenStoreProvider.overrideWithValue(store),
        ],
        child: MaterialApp(
          home: home ??
              Consumer(builder: (context, ref, _) {
                final s = ref.watch(authControllerProvider).value;
                return s is Authenticated
                    ? Text('HOME ${s.user.fullName}')
                    : s == null
                        ? const SizedBox()
                        : const LoginPage();
              }),
        ),
      );
}

Future<_Harness> _pump(WidgetTester tester, {Widget? home, MemoryTokenStore? store}) async {
  tester.view.physicalSize = const Size(1080, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final h = _Harness(IdentityBackend(), store ?? MemoryTokenStore());
  await tester.pumpWidget(h.app(home: home));
  await tester.pumpAndSettle();
  return h;
}

Future<void> _tapKey(WidgetTester tester, String key) async {
  await tester.ensureVisible(find.byKey(Key(key)));
  await tester.tap(find.byKey(Key(key)));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('đăng ký → OTP → đã đăng nhập, token được lưu', (tester) async {
    final h = await _pump(tester);
    await tester.tap(find.text('Tạo tài khoản tập luyện mới'));
    await tester.pumpAndSettle();
    final fields = find.byType(TextFormField);
    await tester.enterText(fields.at(0), 'an@example.com');
    await tester.enterText(fields.at(1), 'An');
    await tester.enterText(fields.at(2), 'Matkhau123');
    await tester.enterText(fields.at(3), 'Matkhau123');
    await tester.tap(find.text('Đăng ký').last);
    await tester.pumpAndSettle();
    expect(h.backend.bodies['/auth/register']!['displayName'], 'An');
    expect(h.store.refresh, isNull, reason: 'chưa có token trước khi xác thực OTP');
    expect(find.byKey(const Key('otp-masked')), findsOneWidget);
    expect(find.text('a***@example.com'), findsOneWidget);

    await tester.enterText(find.byKey(const Key('otp-code')), '000000');
    await _tapKey(tester, 'otp-submit');
    expect(find.byKey(const Key('otp-error')), findsOneWidget);

    await tester.enterText(find.byKey(const Key('otp-code')), '123456');
    await _tapKey(tester, 'otp-submit');
    expect(h.backend.bodies['/auth/otp/verify']!['purpose'], 'REGISTER');
    expect(find.text('HOME An'), findsOneWidget);
    expect(h.store.refresh, 'refresh-1');
  });

  testWidgets('ADMIN_WEB_ONLY hiện thông báo quản trị chỉ đăng nhập web', (tester) async {
    final h = await _pump(tester);
    h.backend.adminLogin = true;
    await tester.enterText(find.byKey(const Key('login-email')), 'admin@example.com');
    await tester.enterText(find.byKey(const Key('login-password')), 'Matkhau123');
    await _tapKey(tester, 'login-submit');
    expect(find.text('Tài khoản quản trị chỉ đăng nhập trên trang quản trị web.'),
        findsOneWidget);
    expect(h.store.refresh, isNull);
  });

  testWidgets('đăng nhập sai → thông báo chung; tài khoản PENDING → màn OTP', (tester) async {
    final h = await _pump(tester);
    await tester.enterText(find.byKey(const Key('login-email')), 'an@example.com');
    await tester.enterText(find.byKey(const Key('login-password')), 'Saimatkhau1');
    await _tapKey(tester, 'login-submit');
    expect(find.text('Email hoặc mật khẩu không đúng.'), findsOneWidget);

    h.backend.pendingLogin = true;
    await tester.enterText(find.byKey(const Key('login-password')), 'Matkhau123');
    await _tapKey(tester, 'login-submit');
    expect(find.byKey(const Key('otp-code')), findsOneWidget);
    expect(h.store.refresh, isNull);
  });

  testWidgets('gửi lại OTP: đếm ngược, hết thì gửi được; 429 dùng Retry-After', (tester) async {
    final h = await _pump(tester);
    h.backend.pendingLogin = true;
    await tester.enterText(find.byKey(const Key('login-email')), 'an@example.com');
    await tester.enterText(find.byKey(const Key('login-password')), 'Matkhau123');
    await _tapKey(tester, 'login-submit');
    expect(find.byKey(const Key('otp-countdown')), findsOneWidget);
    expect(find.byKey(const Key('otp-resend')), findsNothing);

    await tester.pump(const Duration(seconds: 61));
    expect(find.byKey(const Key('otp-resend')), findsOneWidget);

    h.backend.resendCooldown = true;
    await _tapKey(tester, 'otp-resend');
    expect(h.backend.calls.contains('/auth/otp/resend'), isTrue);
    expect(find.textContaining('42'), findsWidgets);
    expect(find.byKey(const Key('otp-countdown')), findsOneWidget);
    expect(find.byKey(const Key('otp-resend')), findsNothing);

    await tester.pump(const Duration(seconds: 43));
    h.backend.resendCooldown = false;
    await _tapKey(tester, 'otp-resend');
    expect(find.byKey(const Key('otp-info')), findsOneWidget);
    expect(find.byKey(const Key('otp-countdown')), findsOneWidget);
  });

  testWidgets('quên mật khẩu → OTP → mật khẩu mới → về đăng nhập', (tester) async {
    final h = await _pump(tester);
    await tester.enterText(find.byKey(const Key('login-email')), 'an@example.com');
    await _tapKey(tester, 'login-forgot');
    await _tapKey(tester, 'forgot-send');
    expect(h.backend.bodies['/auth/password/forgot'], {'email': 'an@example.com'});

    await tester.enterText(find.byKey(const Key('otp-code')), '123456');
    await _tapKey(tester, 'otp-submit');
    expect(h.backend.bodies['/auth/otp/verify']!['purpose'], 'PASSWORD_RESET');

    await tester.enterText(find.byKey(const Key('reset-password')), 'Matkhau456');
    await tester.enterText(find.byKey(const Key('reset-confirm')), 'Matkhau999');
    await _tapKey(tester, 'reset-submit');
    expect(find.text('Mật khẩu nhập lại không khớp'), findsOneWidget);
    expect(h.backend.calls.contains('/auth/password/reset'), isFalse);

    await tester.enterText(find.byKey(const Key('reset-confirm')), 'Matkhau456');
    await _tapKey(tester, 'reset-submit');
    expect(h.backend.bodies['/auth/password/reset'],
        {'resetProof': 'rp_once_1', 'newPassword': 'Matkhau456'});
    expect(find.byKey(const Key('login-submit')), findsOneWidget);
    expect(find.text('Đã đặt lại mật khẩu. Hãy đăng nhập bằng mật khẩu mới.'),
        findsOneWidget);
    expect(h.store.refresh, isNull);
  });

  group('Bảo mật tài khoản', () {
    testWidgets('hiện provider, 2FA chưa hỗ trợ; đổi mật khẩu thành công', (tester) async {
      final h2 = await _pumpLoggedIn(tester);
      expect(find.text('Chưa hỗ trợ'), findsOneWidget);
      expect(find.text('Email và mật khẩu'), findsOneWidget);
      await tester.enterText(find.byKey(const Key('change-current')), 'Matkhau123');
      await tester.enterText(find.byKey(const Key('change-new')), 'Matkhau456');
      await tester.enterText(find.byKey(const Key('change-confirm')), 'Matkhau456');
      await _tapKey(tester, 'change-submit');
      expect(h2.backend.bodies['/auth/password/change'],
          {'currentPassword': 'Matkhau123', 'newPassword': 'Matkhau456'});
      expect(h2.backend.authHeaders['/auth/password/change'], 'Bearer access-1');
      expect(find.byKey(const Key('change-success')), findsOneWidget);
      expect(h2.store.refresh, 'refresh-1');
    });

    testWidgets('sai mật khẩu hiện tại → báo lỗi, KHÔNG bị đăng xuất', (tester) async {
      final h = await _pumpLoggedIn(tester);
      h.backend.wrongCurrentPassword = true;
      await tester.enterText(find.byKey(const Key('change-current')), 'Saimatkhau1');
      await tester.enterText(find.byKey(const Key('change-new')), 'Matkhau456');
      await tester.enterText(find.byKey(const Key('change-confirm')), 'Matkhau456');
      await _tapKey(tester, 'change-submit');
      expect(find.text('Mật khẩu hiện tại không đúng'), findsOneWidget);
      expect(h.store.refresh, 'refresh-1');
      expect(h.backend.calls.where((c) => c == '/auth/refresh'), isEmpty);
    });
  });

  test('logout xóa token local kể cả khi server lỗi, gửi Bearer + refresh token', () async {
    final backend = IdentityBackend()..logoutFails = true;
    final store = MemoryTokenStore();
    final api = ApiClient(backend.client);
    final repo = AuthRepository(AuthApi(api), api, store);
    await repo.login('an@example.com', 'Matkhau123');
    expect(store.refresh, 'refresh-1');
    expect(await repo.logout(), isFalse);
    expect(store.refresh, isNull);
    expect(backend.bodies['/auth/logout'], {'refreshToken': 'refresh-1'});
    expect(backend.authHeaders['/auth/logout'], 'Bearer access-1');
  });
}

/// Đã đăng nhập (qua repo) rồi mở màn Bảo mật tài khoản.
Future<_Harness> _pumpLoggedIn(WidgetTester tester) async {
  tester.view.physicalSize = const Size(1080, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final h = _Harness(IdentityBackend(), MemoryTokenStore());
  await tester.pumpWidget(h.app(
    home: Consumer(builder: (context, ref, _) {
      final s = ref.watch(authControllerProvider).value;
      if (s is Authenticated) return const AccountSecurityPage();
      return Scaffold(
        body: TextButton(
          key: const Key('do-login'),
          onPressed: () =>
              ref.read(authControllerProvider.notifier).login('an@example.com', 'Matkhau123'),
          child: const Text('login'),
        ),
      );
    }),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const Key('do-login')));
  await tester.pumpAndSettle();
  return h;
}
