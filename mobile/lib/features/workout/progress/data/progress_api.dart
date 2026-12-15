import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import 'progress_models.dart';

/// /api/v1/personal-records và /api/v1/exercises/{id}/progress (docs/42 §3 F4, F5).
class ProgressApi {
  ProgressApi(this._auth);

  final AuthRepository _auth;

  Future<List<WorkoutRecord>> records() async => parseWorkoutRecords(
    await _auth.authorizedRequestJson('GET', '/api/v1/personal-records?size=200'),
  );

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
