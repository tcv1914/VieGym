import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import '../../auth/data/auth_repository.dart';
import 'health_models.dart';

/// `/health/profile`, `/health/metrics`, `PUT /users/me` (API_specs.md §3) qua [AuthRepository].
class HealthApi {
  HealthApi(this._auth);

  final AuthRepository _auth;

  static const _profile = '/api/v1/health/profile';

  /// null = chưa onboarding (404 HEALTH_PROFILE_REQUIRED). Lỗi khác vẫn ném ra.
  Future<HealthProfileInput?> fetchProfile() async {
    try {
      final body = (await _auth.authorizedRequest('GET', _profile))!;
      final p = body['profile'];
      return HealthProfileInput.fromJson(
        p is Map<String, dynamic> ? p : body,
      );
    } on ApiException catch (e) {
      if (e.statusCode == 404 && e.code == 'HEALTH_PROFILE_REQUIRED') {
        return null;
      }
      rethrow;
    }
  }

  Future<HealthResult> fetchMetrics() async => HealthResult.fromJson(
    (await _auth.authorizedRequest('GET', '/api/v1/health/metrics'))!,
  );

  Future<HealthResult> create(HealthProfileInput input) async =>
      HealthResult.fromJson(
        (await _auth.authorizedRequest(
          'POST',
          _profile,
          body: input.toCreateJson(),
        ))!,
      );

  Future<HealthResult> update(HealthProfileInput input) async =>
      HealthResult.fromJson(
        (await _auth.authorizedRequest(
          'PUT',
          _profile,
          body: input.toUpdateJson(),
        ))!,
      );

  static const _prefs = '/api/v1/preferences';

  /// Món không ăn được (dị ứng, kiêng, không thích): `dislikedFoods` của `/preferences`.
  Future<List<String>> fetchAvoidFoods() async {
    final body = await _auth.authorizedRequest('GET', _prefs);
    return [for (final v in (body?['dislikedFoods'] as List? ?? const [])) '$v'];
  }

  /// PUT `/preferences` thay cả document nên đọc trước, chỉ đổi `dislikedFoods`.
  Future<List<String>> saveAvoidFoods(List<String> foods) async {
    final doc = Map<String, dynamic>.from(
      await _auth.authorizedRequest('GET', _prefs) ?? const {},
    );
    doc['dislikedFoods'] = foods;
    final body = await _auth.authorizedRequest('PUT', _prefs, body: doc);
    return [for (final v in (body?['dislikedFoods'] as List? ?? foods)) '$v'];
  }

  Future<void> updateDisplayName(String displayName) => _auth
      .authorizedRequest('PUT', '/api/v1/users/me', body: {'displayName': displayName});
}

final healthApiProvider = Provider<HealthApi>(
  (ref) => HealthApi(ref.watch(authRepositoryProvider)),
);
