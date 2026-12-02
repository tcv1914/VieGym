import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../dashboard/application/dashboard_providers.dart';
import '../../calendar/application/calendar_providers.dart';
import '../../progress/application/progress_providers.dart';
import '../../schedule/application/schedule_providers.dart';
import 'log_providers.dart';

/// Sau khi ghi/sửa/xóa một buổi: mọi nơi đọc từ log phải tải lại (lịch tuần, Tổng quan,
/// lịch sử, kỷ lục và biểu đồ tiến bộ — PR tính lúc đọc nên đổi theo).
void refreshAfterLogChange(WidgetRef ref, {String? scheduleId, String? logId}) {
  ref.invalidate(weekSchedulesProvider);
  ref.invalidate(dashboardProvider);
  ref.invalidate(calendarMonthProvider);
  if (scheduleId != null) ref.invalidate(scheduleDetailProvider(scheduleId));
  if (logId != null) ref.invalidate(logDetailProvider(logId));
  ref.invalidate(workoutRecordsProvider);
  ref.invalidate(exerciseProgressProvider);
  ref.read(logHistoryVersionProvider.notifier).bump();
}
