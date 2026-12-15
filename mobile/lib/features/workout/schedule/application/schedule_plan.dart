import '../../../../core/format/date_format.dart';

/// Một lịch sẽ tạo: ngày + chỉ số buổi trong giáo án.
class PlannedSlot {
  const PlannedSlot(this.date, this.dayIndex);

  final DateTime date;
  final int dayIndex;
}

/// Xem trước kết quả của `POST /workout-schedules/generate`: các ngày thuộc [weekdays] trong
/// cửa sổ [start, start + 7×weeks − 1] (trượt theo ngày bắt đầu, không căn theo tuần), buổi của
/// giáo án xoay vòng theo thứ tự (i % dayCount) như backend.
/// [weekdays] dùng `DateTime.monday`..`DateTime.sunday` (= ISO 1..7 của API).
List<PlannedSlot> planSlots({
  required DateTime start,
  required Set<int> weekdays,
  required int weeks,
  required int dayCount,
}) {
  if (dayCount <= 0 || weekdays.isEmpty) return const [];
  final first = dateOnly(start);
  final out = <PlannedSlot>[];
  for (var i = 0; i < 7 * weeks; i++) {
    final date = addDays(first, i);
    if (!weekdays.contains(date.weekday)) continue;
    out.add(PlannedSlot(date, out.length % dayCount));
  }
  return out;
}
