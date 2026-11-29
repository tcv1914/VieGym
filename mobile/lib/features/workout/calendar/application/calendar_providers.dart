import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../../log/data/log_api.dart';
import '../../log/data/log_models.dart';
import '../../schedule/data/schedule_api.dart';
import '../../schedule/data/schedule_models.dart';
import '../data/calendar_api.dart';
import '../data/calendar_models.dart';

void _requireSession(Ref ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
}

/// Lịch của tháng `YYYY-MM`. Phụ thuộc phiên đăng nhập.
final calendarMonthProvider = FutureProvider.autoDispose
    .family<WorkoutCalendar, String>((ref, month) {
      _requireSession(ref);
      return ref.read(calendarApiProvider).month(month);
    }, retry: (retryCount, error) => null);

/// Lịch của một ngày (cho bottom sheet).
final daySchedulesProvider = FutureProvider.autoDispose
    .family<ScheduleList, DateTime>((ref, day) {
      _requireSession(ref);
      return ref.read(scheduleApiProvider).range(day, day);
    }, retry: (retryCount, error) => null);

/// Log của một ngày (tối đa 50 buổi).
final dayLogsProvider = FutureProvider.autoDispose.family<LogPage, DateTime>((
  ref,
  day,
) {
  _requireSession(ref);
  return ref.read(logApiProvider).list(from: day, to: day, size: 50);
}, retry: (retryCount, error) => null);
