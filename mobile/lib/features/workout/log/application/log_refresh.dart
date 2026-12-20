import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../dashboard/application/dashboard_providers.dart';
import '../../calendar/application/calendar_providers.dart';
import '../../progress/application/progress_providers.dart';
import '../../schedule/application/schedule_providers.dart';
import 'log_providers.dart';

/// Sau khi ghi/sửa/xóa một buổi: mọi nơi đọc từ log phải tải lại (lịch tuần, Tổng quan,
/// lịch sử, kỷ lục và biểu đồ tiến bộ — PR tính lúc đọc nên đổi theo).
void refreshAfterLogChange(WidgetRef ref, {String? scheduleId, String? logId}) =>
    refreshAfterLogChangeIn(
      ProviderScope.containerOf(ref.context),
      scheduleId: scheduleId,
      logId: logId,
    );

/// Như [refreshAfterLogChange] nhưng dùng container lấy trước khi `await`, nên vẫn làm mới được
/// khi màn hình đã bị đóng.
void refreshAfterLogChangeIn(
  ProviderContainer c, {
  String? scheduleId,
  String? logId,
}) {
  c.invalidate(weekSchedulesProvider);
  c.invalidate(dashboardProvider);
  c.invalidate(calendarMonthProvider);
  if (scheduleId != null) c.invalidate(scheduleDetailProvider(scheduleId));
  if (logId != null) c.invalidate(logDetailProvider(logId));
  c.invalidate(workoutRecordsProvider);
  c.invalidate(exerciseProgressProvider);
  c.read(logHistoryVersionProvider.notifier).bump();
}
