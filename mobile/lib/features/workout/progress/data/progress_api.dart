import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import 'progress_models.dart';

/// /api/v1/personal-records và /api/v1/exercises/{id}/progress (docs/42 §3 F4, F5).
class ProgressApi {
  ProgressApi(this._auth);

  final AuthRepository _auth;

  /// Backend từ chối `size` > 100 (400 VALIDATION_ERROR), nên đọc lần lượt từng trang.
  static const recordsPageSize = 100;

  /// Giới hạn số trang để không lặp vô hạn nếu server trả `hasNext` sai.
  static const _maxRecordPages = 20;

  Future<List<WorkoutRecord>> records() async {
    final all = <WorkoutRecord>[];
    for (var page = 0; page < _maxRecordPages; page++) {
      final body = await _auth.authorizedRequestJson(
        'GET',
        '/api/v1/personal-records?page=$page&size=$recordsPageSize',
      );
      all.addAll(parseWorkoutRecords(body));
      if (body is! Map<String, dynamic> || body['hasNext'] != true) break;
    }
    return all;
  }

  /// Khoảng đóng [from, to] theo ngày tập; tối đa 366 ngày.
  Future<ExerciseProgress> progress(
    String exerciseId, {
    required DateTime from,
    required DateTime to,
  }) async {
    final path = Uri(
      path: '/api/v1/exercises/${Uri.encodeComponent(exerciseId)}/progress',
      queryParameters: {'from': isoDate(from), 'to': isoDate(to)},
    ).toString();
    return ExerciseProgress.fromJson(
      (await _auth.authorizedRequest('GET', path))!,
    );
  }
}

final progressApiProvider = Provider<ProgressApi>(
  (ref) => ProgressApi(ref.watch(authRepositoryProvider)),
);
