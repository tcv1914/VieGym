import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../auth/data/auth_repository.dart';
import 'weight_models.dart';

/// `/weight-logs` (API_specs §3). Ghi = upsert theo ngày: `PUT /weight-logs/{loggedDate}`.
class WeightApi {
  WeightApi(this._auth);

  final AuthRepository _auth;

  static const _path = '/api/v1/weight-logs';

  /// Mới nhất trước (`sort=loggedDate,desc`).
  Future<List<WeightLog>> list({int page = 0, int size = 100}) async {
    final body = await _auth.authorizedRequestJson(
      'GET',
      '$_path?page=$page&size=$size&sort=loggedDate,desc',
    );
    final items = body is List
        ? body
        : ((body as Map<String, dynamic>)['content'] ?? body['items']) as List;
    return [
      for (final item in items)
        WeightLog.fromJson(item as Map<String, dynamic>),
    ];
  }

  Future<WeightUpdateResult> put({
    required DateTime date,
    required double weightKg,
    String? note,
  }) async => WeightUpdateResult.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      '$_path/${isoDate(date)}',
      body: {
        'weightKg': weightKg,
        if (note != null && note.trim().isNotEmpty) 'note': note.trim(),
      },
    ))!,
  );

  Future<WeightTrend> trend({int days = 30}) async => WeightTrend.fromJson(
    (await _auth.authorizedRequest('GET', '$_path/trend?days=$days'))!,
  );
}

final weightApiProvider = Provider<WeightApi>(
  (ref) => WeightApi(ref.watch(authRepositoryProvider)),
);
