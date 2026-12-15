import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';

/// Phiên bản điều khoản mặc định khi chưa đọc được từ server (server là nguồn đúng, D8).
const defaultConsentVersion = 'v1.0';

class AiConsent {
  const AiConsent({
    required this.enabled,
    required this.consentVersion,
    this.acceptedAt,
    this.updatedAt,
  });

  factory AiConsent.fromJson(Map<String, dynamic> json) {
    DateTime? time(Object? v) =>
        v == null ? null : DateTime.parse(v as String).toLocal();
    return AiConsent(
      enabled: json['mode'] == 'ENABLED',
      consentVersion: json['consentVersion'] as String? ?? defaultConsentVersion,
      acceptedAt: time(json['acceptedAt']),
      updatedAt: time(json['updatedAt']),
    );
  }

  final bool enabled;
  final String consentVersion;
  final DateTime? acceptedAt;
  final DateTime? updatedAt;
}

/// Nguồn ghi nhận khi đổi consent (`PUT /ai/consent`).
enum ConsentSource {
  onboarding('ONBOARDING'),
  settings('SETTINGS');

  const ConsentSource(this.code);

  final String code;
}

/// /api/v1/ai/consent (API_specs §6, docs/54 D8).
class ConsentApi {
  ConsentApi(this._auth);

  final AuthRepository _auth;

  static const _path = '/api/v1/ai/consent';

  Future<AiConsent> get() async =>
      AiConsent.fromJson((await _auth.authorizedRequest('GET', _path))!);

  /// 422 `CONSENT_VERSION_MISMATCH` nếu [consentVersion] không phải bản hiện hành.
  Future<AiConsent> put({
    required bool enabled,
    required String consentVersion,
    required ConsentSource source,
  }) async => AiConsent.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      _path,
      body: {
        'mode': enabled ? 'ENABLED' : 'DISABLED',
        'consentVersion': consentVersion,
        'source': source.code,
      },
    ))!,
  );
}

final consentApiProvider = Provider<ConsentApi>(
  (ref) => ConsentApi(ref.watch(authRepositoryProvider)),
);
