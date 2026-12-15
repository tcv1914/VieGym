class AuthUser {
  const AuthUser({
    required this.id,
    required this.email,
    required this.fullName,
    required this.role,
    required this.hasHealthProfile,
    this.authProvider = 'LOCAL',
    this.status = 'ACTIVE',
    this.equipmentCompleted = true,
  });

  /// Đọc cả dạng v2 (`displayName`, `onboarding{}`) lẫn dạng cũ (`fullName`, `hasHealthProfile`).
  factory AuthUser.fromJson(Map<String, dynamic> json) {
    final onboarding = json['onboarding'];
    return AuthUser(
      id: json['id'].toString(),
      email: json['email'] as String,
      fullName: (json['displayName'] ?? json['fullName']) as String,
      role: json['role'] as String,
      hasHealthProfile: onboarding is Map
          ? onboarding['healthProfileCompleted'] as bool? ?? false
          : json['hasHealthProfile'] as bool? ?? false,
      authProvider: json['authProvider'] as String? ?? 'LOCAL',
      status: json['status'] as String? ?? 'ACTIVE',
      equipmentCompleted: onboarding is Map
          ? onboarding['equipmentCompleted'] as bool? ?? false
          : true,
    );
  }

  AuthUser copyWith({
    String? fullName,
    bool? hasHealthProfile,
    bool? equipmentCompleted,
  }) => AuthUser(
    id: id,
    email: email,
    fullName: fullName ?? this.fullName,
    role: role,
    hasHealthProfile: hasHealthProfile ?? this.hasHealthProfile,
    authProvider: authProvider,
    status: status,
    equipmentCompleted: equipmentCompleted ?? this.equipmentCompleted,
  );

  final String id;
  final String email;
  final String fullName;
  final String role;
  final bool hasHealthProfile;
  final String authProvider;
  final String status;

  /// `onboarding.equipmentCompleted`; dạng cũ không có thì coi như đã xong.
  final bool equipmentCompleted;
}

/// `AuthSession` của API_specs.md §2 (audience MOBILE_USER).
class AuthSession {
  const AuthSession({
    required this.accessToken,
    required this.refreshToken,
    required this.user,
    this.audience = 'MOBILE_USER',
    this.expiresIn,
  });

  factory AuthSession.fromJson(Map<String, dynamic> json) => AuthSession(
        accessToken: json['accessToken'] as String,
        refreshToken: json['refreshToken'] as String,
        audience: json['audience'] as String? ?? 'MOBILE_USER',
        expiresIn: (json['expiresIn'] ?? json['accessTokenExpiresIn']) as int?,
        user: AuthUser.fromJson(json['user'] as Map<String, dynamic>),
      );

  final String accessToken;
  final String refreshToken;
  final String audience;
  final int? expiresIn;
  final AuthUser user;
}

/// Thử thách OTP (đăng ký / quên mật khẩu).
class OtpChallenge {
  const OtpChallenge({
    required this.challengeId,
    required this.maskedDestination,
    required this.purpose,
    this.expiresAt,
    this.resendAvailableAt,
  });

  factory OtpChallenge.fromJson(Map<String, dynamic> json) => OtpChallenge(
        challengeId: json['challengeId'].toString(),
        maskedDestination: json['maskedDestination'] as String? ?? '',
        purpose: json['purpose'] as String? ?? 'REGISTER',
        expiresAt: _time(json['expiresAt']),
        resendAvailableAt: _time(json['resendAvailableAt']),
      );

  final String challengeId;
  final String maskedDestination;
  final String purpose;
  final DateTime? expiresAt;
  final DateTime? resendAvailableAt;

  /// Số giây còn lại tới khi được gửi lại (>= 0); 0 nếu không rõ.
  int cooldownSeconds([DateTime? now]) {
    final at = resendAvailableAt;
    if (at == null) return 0;
    final diff = at.difference(now ?? DateTime.now()).inSeconds;
    return diff < 0 ? 0 : diff;
  }
}

DateTime? _time(Object? v) => v is String ? DateTime.tryParse(v) : null;

/// Kết quả đăng nhập: hoặc phiên, hoặc challenge (tài khoản PENDING, chưa có token).
class LoginResult {
  const LoginResult({this.session, this.challenge});

  final AuthSession? session;
  final OtpChallenge? challenge;
}

/// Kết quả `/auth/otp/verify`: REGISTER có [session], PASSWORD_RESET có [resetProof].
class OtpVerifyResult {
  const OtpVerifyResult({required this.purpose, this.session, this.resetProof});

  factory OtpVerifyResult.fromJson(Map<String, dynamic> json) {
    final session = json['session'];
    return OtpVerifyResult(
      purpose: json['purpose'] as String? ?? '',
      session: session is Map<String, dynamic>
          ? AuthSession.fromJson(session)
          : null,
      resetProof: json['resetProof'] as String?,
    );
  }

  final String purpose;
  final AuthSession? session;
  final String? resetProof;
}

/// Refresh bị từ chối (401/403) hoặc không lưu được refresh mới: phải đăng nhập lại.
class SessionExpiredException implements Exception {
  const SessionExpiredException([
    this.message = 'Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.',
  ]);

  final String message;

  @override
  String toString() => message;
}
