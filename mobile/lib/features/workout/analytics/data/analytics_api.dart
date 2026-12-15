import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';
import 'analytics_models.dart';

/// /api/v1/progress/analytics và /api/v1/progress/recovery (docs/53 D7, D8).
class AnalyticsApi {
  AnalyticsApi(this._auth);

  final AuthRepository _auth;

  Future<Analytics> analytics(AnalyticsRange range) async => Analytics.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '/api/v1/progress/analytics?range=${range.code}',
    ))!,
  );

  Future<List<MuscleRecovery>> recovery() async => parseRecovery(
    await _auth.authorizedRequestJson('GET', '/api/v1/progress/recovery'),
  );
}

final analyticsApiProvider = Provider<AnalyticsApi>(
  (ref) => AnalyticsApi(ref.watch(authRepositoryProvider)),
);
