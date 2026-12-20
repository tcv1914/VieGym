import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/config/app_config.dart';
import '../../../core/network/api_client.dart';
import 'auth_api.dart';
import 'auth_models.dart';
import 'token_store.dart';

/// Giữ access token trong bộ nhớ, refresh token trong [TokenStore], và gắn Bearer
/// cho mọi request riêng tư.
class AuthRepository {
  AuthRepository(this._authApi, this._api, this._store);

  final AuthApi _authApi;
  final ApiClient _api;
  final TokenStore _store;

  String? _accessToken;
  // Single-flight: mọi request gặp 401 cùng lúc chờ chung một lần refresh.
  Future<void>? _refreshing;

  // 401 do sai mật khẩu hiện tại, không phải access token hết hạn: không refresh/đăng xuất.
  static const _notTokenFailure = {'INVALID_CREDENTIALS', 'INVALID_CURRENT_PASSWORD'};

  /// Gọi khi backend từ chối refresh (phiên bị thu hồi, hết hạn, tài khoản khóa).
  void Function(String message)? onSessionExpired;

  /// Đăng nhập: phiên (đã lưu token) hoặc challenge OTP khi tài khoản còn PENDING.
  Future<LoginResult> login(String email, String password) async {
    final result = await _authApi.login(email, password);
    final session = result.session;
    if (session != null) await _startSession(session);
    return result;
  }

  /// Xác thực OTP đăng ký; thành công thì đăng nhập luôn.
  Future<AuthUser> verifyRegisterOtp(String challengeId, String code) async {
    final result = await _authApi.verifyOtp(
        challengeId: challengeId, purpose: 'REGISTER', code: code);
    final session = result.session;
    if (session == null) throw StateError('Thiếu session sau khi xác thực OTP');
    await _startSession(session);
    return session.user;
  }

  // Chỉ coi là đã đăng nhập sau khi refresh token đã ghi xong.
  Future<void> _startSession(AuthSession session) async {
    // Phiên mới: không cho request mới nhập vào lần refresh của phiên cũ còn đang bay.
    _sessionGeneration++;
    _refreshing = null;
    await _store.saveRefresh(session.refreshToken);
    _accessToken = session.accessToken;
  }

  Future<void> changePassword(String currentPassword, String newPassword) async {
    await authorizedRequest('POST', '/api/v1/auth/password/change', body: {
      'currentPassword': currentPassword,
      'newPassword': newPassword,
    });
  }

  /// App mở lại: dùng refresh token đã lưu để lấy phiên mới. null = chưa đăng nhập.
  /// Lỗi mạng ném [NetworkException] và giữ nguyên refresh token để thử lại.
  Future<AuthUser?> restore() async {
    if (await _store.readRefresh() == null) return null;
    await _refreshShared();
    return me();
  }

  Future<AuthUser> me() async =>
      AuthUser.fromJson((await authorizedRequest('GET', '/api/v1/users/me'))!);

  /// Gặp 401 thì refresh một lần rồi gửi lại tối đa một lần. Backend trả 401 trước
  /// khi xử lý nghiệp vụ nên gửi lại không tạo bản ghi trùng.
  Future<Map<String, dynamic>?> authorizedRequest(
    String method,
    String path, {
    Object? body,
    Duration timeout = apiTimeout,
    Map<String, String>? headers,
  }) async =>
      await authorizedRequestJson(method, path, body: body, timeout: timeout, headers: headers)
          as Map<String, dynamic>?;

  /// Như [authorizedRequest] nhưng body có thể là mảng JSON trần.
  Future<Object?> authorizedRequestJson(
    String method,
    String path, {
    Object? body,
    Duration timeout = apiTimeout,
    Map<String, String>? headers,
  }) async {
    if (_accessToken == null) await _refreshShared();
    final usedToken = _accessToken;
    try {
      return await _api.requestJson(method, path,
          body: body, accessToken: usedToken, timeout: timeout, headers: headers);
    } on ApiException catch (e) {
      if (e.statusCode != 401 || _notTokenFailure.contains(e.code)) rethrow;
    }
    // Request khác có thể đã refresh xong trong lúc chờ; khi đó dùng luôn token mới.
    if (_accessToken == usedToken) await _refreshShared();
    try {
      return await _api.requestJson(method, path,
          body: body, accessToken: _accessToken, timeout: timeout, headers: headers);
    } on ApiException catch (e) {
      if (e.statusCode == 401 && !_notTokenFailure.contains(e.code)) {
        await _expire(const SessionExpiredException());
      }
      rethrow;
    }
  }

  /// Trả false nếu máy chủ chưa xác nhận thu hồi (mất mạng, lỗi bất kỳ); phiên local luôn bị xóa.
  Future<bool> logout() async {
    var confirmed = true;
    try {
      final refresh = await _store.readRefresh();
      if (refresh != null) {
        await _authApi.logout(refresh, accessToken: _accessToken);
      }
    } catch (_) {
      confirmed = false;
    }
    await _clearLocal();
    return confirmed;
  }

  Future<void> _refreshShared() {
    final existing = _refreshing;
    if (existing != null) return existing;
    late final Future<void> current;
    current = _refresh().whenComplete(() {
      // Chỉ xóa nếu vẫn là lần refresh này (phiên mới có thể đã đặt lại).
      if (identical(_refreshing, current)) _refreshing = null;
    });
    return _refreshing = current;
  }

  /// Tăng mỗi lần xóa phiên local; refresh đang bay thấy đổi thì bỏ token mới.
  int _sessionGeneration = 0;

  Future<void> _refresh() async {
    final generation = _sessionGeneration;
    final refresh = await _store.readRefresh();
    if (refresh == null) {
      if (generation != _sessionGeneration) throw const SessionExpiredException();
      await _expire(const SessionExpiredException());
    }
    final AuthSession pair;
    try {
      pair = await _authApi.refresh(refresh);
    } on ApiException catch (e) {
      // 401 token không hợp lệ, 403 tài khoản khóa. 5xx: giữ refresh để thử lại.
      if (e.statusCode == 401 || e.statusCode == 403) {
        // Phiên đã đổi (đăng xuất/đăng nhập lại) trong lúc chờ: không xóa phiên mới.
        if (generation != _sessionGeneration) throw const SessionExpiredException();
        await _expire(SessionExpiredException(
            e.statusCode == 403 ? e.message : const SessionExpiredException().message));
      }
      rethrow;
    }
    // Đã đăng xuất trong lúc refresh: bỏ token mới, không ghi lại phiên.
    if (generation != _sessionGeneration) {
      throw const SessionExpiredException();
    }
    try {
      await _store.saveRefresh(pair.refreshToken);
    } catch (_) {
      // Token cũ đã bị tiêu thụ ở backend; không thể tiếp tục dùng nó.
      await _expire(const SessionExpiredException(
          'Không lưu được phiên đăng nhập trên máy, vui lòng đăng nhập lại.'));
    }
    if (generation != _sessionGeneration) {
      // Logout xen vào lúc đang ghi: chỉ xóa nếu kho còn đúng token vừa ghi
      // (không xóa token của lần đăng nhập mới).
      try {
        if (await _store.readRefresh() == pair.refreshToken) await _store.clear();
      } catch (_) {}
      throw const SessionExpiredException();
    }
    _accessToken = pair.accessToken;
  }

  Future<Never> _expire(SessionExpiredException error) async {
    await _clearLocal();
    onSessionExpired?.call(error.message);
    throw error;
  }

  Future<void> _clearLocal() async {
    _sessionGeneration++;
    _accessToken = null;
    _refreshing = null;
    try {
      await _store.clear();
    } catch (_) {
      // Không xóa được thì refresh cũ cũng đã bị thu hồi/tiêu thụ ở backend.
    }
  }
}

final authRepositoryProvider = Provider<AuthRepository>((ref) => AuthRepository(
      ref.watch(authApiProvider),
      ref.watch(apiClientProvider),
      ref.watch(tokenStoreProvider),
    ));
