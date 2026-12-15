import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import 'auth_models.dart';

/// Các endpoint /auth/* (API_specs.md §2); không giữ trạng thái.
class AuthApi {
  AuthApi(this._api);

  final ApiClient _api;

  /// Tạo tài khoản PENDING + gửi OTP; chưa có token.
  Future<OtpChallenge> register({
    required String email,
    required String password,
    required String displayName,
  }) async =>
      OtpChallenge.fromJson((await _api.request('POST', '/api/v1/auth/register',
          body: {
            'displayName': displayName,
            'email': email,
            'password': password,
          }))!);

  /// 200 kèm phiên. Tài khoản PENDING: backend trả 403 `ACCOUNT_PENDING` với `data.challenge`
  /// (không token) → chuyển sang nhập OTP; nếu đang cooldown thì không có challenge → ném lỗi.
  Future<LoginResult> login(String email, String password) async {
    final Map<String, dynamic> data;
    try {
      data = (await _api.request('POST', '/api/v1/auth/login',
          body: {'email': email, 'password': password}))!;
    } on ApiException catch (e) {
      final challenge = e.details['challenge'];
      if (e.code == 'ACCOUNT_PENDING' && challenge is Map<String, dynamic>) {
        return LoginResult(challenge: OtpChallenge.fromJson(challenge));
      }
      rethrow;
    }
    if (data['accessToken'] != null) {
      return LoginResult(session: AuthSession.fromJson(data));
    }
    final challenge = data['challenge'];
    return LoginResult(
        challenge: OtpChallenge.fromJson(
            challenge is Map<String, dynamic> ? challenge : data));
  }

  Future<OtpVerifyResult> verifyOtp({
    required String challengeId,
    required String purpose,
    required String code,
  }) async =>
      OtpVerifyResult.fromJson((await _api.request(
          'POST', '/api/v1/auth/otp/verify',
          body: {'challengeId': challengeId, 'purpose': purpose, 'code': code}))!);

  /// 429 `OTP_COOLDOWN` kèm `Retry-After` (xem [ApiException.retryAfterSeconds]).
  Future<OtpChallenge> resendOtp({
    required String challengeId,
    required String purpose,
  }) async =>
      OtpChallenge.fromJson((await _api.request(
          'POST', '/api/v1/auth/otp/resend',
          body: {'challengeId': challengeId, 'purpose': purpose}))!);

  Future<AuthSession> refresh(String refreshToken) async =>
      AuthSession.fromJson((await _api.request('POST', '/api/v1/auth/refresh',
          body: {'refreshToken': refreshToken}))!);

  Future<void> logout(String refreshToken, {String? accessToken}) =>
      _api.request('POST', '/api/v1/auth/logout',
          body: {'refreshToken': refreshToken}, accessToken: accessToken);

  /// Luôn 200 trung tính (BR-A06); `data` chỉ có challenge khi email hợp lệ, nên có thể null.
  Future<OtpChallenge?> forgotPassword(String email) async {
    final data = await _api
        .request('POST', '/api/v1/auth/password/forgot', body: {'email': email});
    return data == null || data['challengeId'] == null
        ? null
        : OtpChallenge.fromJson(data);
  }

  /// Không cấp token: đặt lại xong phải đăng nhập lại.
  Future<void> resetPassword({
    required String resetProof,
    required String newPassword,
  }) =>
      _api.request('POST', '/api/v1/auth/password/reset',
          body: {'resetProof': resetProof, 'newPassword': newPassword});
}

final authApiProvider =
    Provider<AuthApi>((ref) => AuthApi(ref.watch(apiClientProvider)));
