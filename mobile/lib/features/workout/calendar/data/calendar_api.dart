import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';
import 'calendar_models.dart';

/// /api/v1/workout-calendar (docs/43 §3).
class CalendarApi {
  CalendarApi(this._auth);

  final AuthRepository _auth;

  /// [month] dạng `YYYY-MM`.
  Future<WorkoutCalendar> month(String month) async {
    final path = Uri(
      path: '/api/v1/workout-calendar',
      queryParameters: {'month': month},
    ).toString();
    return WorkoutCalendar.fromJson(
      (await _auth.authorizedRequest('GET', path))!,
    );
  }
}

final calendarApiProvider = Provider<CalendarApi>(
  (ref) => CalendarApi(ref.watch(authRepositoryProvider)),
);
