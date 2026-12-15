import 'dart:convert';

import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_api.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/auth/data/auth_repository.dart';
import 'package:mobile/features/auth/data/token_store.dart';

/// Backend giả cho thư viện bài tập / món ăn: trả envelope `{success, message, data}`
/// đúng contract docs/50 §4.

class MemoryTokenStore implements TokenStore {
  String? refresh;

  @override
  Future<String?> readRefresh() async => refresh;

  @override
  Future<void> saveRefresh(String token) async => refresh = token;

  @override
  Future<void> clear() async => refresh = null;
}

/// Đã đăng nhập sẵn, không gọi backend khi khôi phục phiên.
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

http.Response jsonResponse(int status, Object? body) => http.Response(
  body == null ? '' : jsonEncode(body),
  status,
  headers: {'content-type': 'application/json; charset=utf-8'},
);

/// 200 + envelope.
http.Response ok(Object? data) =>
    jsonResponse(200, {'success': true, 'message': 'OK', 'data': data});

http.Response noContent() => http.Response('', 204);

/// Lỗi theo API_specs §1.6.
http.Response apiError(int status, String code, String message) =>
    jsonResponse(status, {
      'success': false,
      'code': code,
      'message': message,
      'data': null,
      'errors': [],
      'correlationId': 'c-1',
      'timestamp': '2026-12-15T00:00:00Z',
    });

Map<String, dynamic> pageOf(
  List<Map<String, dynamic>> content, {
  int page = 0,
  int total = 0,
  bool hasNext = false,
}) => {
  'content': content,
  'page': page,
  'size': 20,
  'totalElements': total == 0 ? content.length : total,
  'totalPages': 1,
  'hasNext': hasNext,
};

/// Đăng nhập với backend giả rồi trả AuthRepository dùng chung phiên đó.
Future<AuthRepository> signedInRepository(
  Future<http.Response> Function(http.Request) handler,
) async {
  final client = MockClient((request) async {
    if (request.url.path == '/api/v1/auth/login') {
      return ok({
        'tokenType': 'Bearer',
        'accessToken': 'access-1',
        'accessTokenExpiresIn': 900,
        'refreshToken': 'refresh-1',
        'user': {
          'id': 'u1',
          'email': 'a@example.com',
          'fullName': 'A',
          'role': 'USER',
          'hasHealthProfile': false,
        },
      });
    }
    return handler(request);
  });
  final api = ApiClient(client);
  final auth = AuthRepository(AuthApi(api), api, MemoryTokenStore());
  await auth.login('a@example.com', 'Matkhau123');
  return auth;
}
