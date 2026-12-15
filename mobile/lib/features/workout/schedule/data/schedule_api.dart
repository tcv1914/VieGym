import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import 'schedule_models.dart';

/// /api/v1/workout-schedules (API_specs §4, docs/53 D1). Không có API hoàn thành buổi:
/// COMPLETED chỉ qua kết thúc buổi tập (session).
class ScheduleApi {
  ScheduleApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/workout-schedules';

  /// Khoảng đóng [from, to] theo ngày.
  Future<ScheduleList> range(DateTime from, DateTime to) async {
    final path = Uri(
      path: _base,
      queryParameters: {'from': isoDate(from), 'to': isoDate(to)},
    ).toString();
    return ScheduleList.fromJson((await _auth.authorizedRequest('GET', path))!);
  }

  Future<ScheduleDetail> detail(String id) async => ScheduleDetail.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '$_base/${Uri.encodeComponent(id)}',
    ))!,
  );

  /// [startTime] "HH:mm"; gửi lên "HH:mm:00".
  Future<ScheduleDetail> create({
    String? workoutProgramId,
    required String workoutDayId,
    required DateTime date,
    String? startTime,
    String? title,
    String? note,
  }) async => ScheduleDetail.fromJson(
    (await _auth.authorizedRequest(
      'POST',
      _base,
      body: {
        'workoutProgramId': ?workoutProgramId,
        'workoutDayId': workoutDayId,
        'scheduledDate': isoDate(date),
        'scheduledTime': startTime == null ? null : '$startTime:00',
        'title': ?title,
        'note': note,
      },
    ))!,
  );

  /// Sinh lịch hàng loạt (201): các thứ [weekdays] (ISO 1=T2..7=CN) trong [weeks] tuần từ
  /// [startDate], xoay vòng các buổi của giáo án. Trả số lịch đã tạo; lỗi thì không tạo gì.
  Future<int> generate({
    required String workoutProgramId,
    required DateTime startDate,
    required int weeks,
    required List<int> weekdays,
    String? startTime,
  }) async {
    final json = (await _auth.authorizedRequest(
      'POST',
      '$_base/generate',
      body: {
        'workoutProgramId': workoutProgramId,
        'startDate': isoDate(startDate),
        'weeks': weeks,
        'weekdays': weekdays,
        'scheduledTime': startTime == null ? null : '$startTime:00',
      },
    ))!;
    return (json['created'] as num?)?.toInt() ??
        (json['items'] as List? ?? const []).length;
  }

  /// Dời ngày/giờ/ghi chú của lịch PLANNED.
  Future<ScheduleDetail> update(
    String id, {
    required DateTime date,
    String? startTime,
    String? note,
  }) async => ScheduleDetail.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      '$_base/${Uri.encodeComponent(id)}',
      body: {
        'scheduledDate': isoDate(date),
        'scheduledTime': startTime == null ? null : '$startTime:00',
        'note': note,
      },
    ))!,
  );

  /// DELETE = chuyển CANCELLED (200, trả chi tiết lịch, bỏ qua ở đây); quá cutoff+grace → 409 INVALID_STATE_TRANSITION.
  Future<void> cancel(String id, {String? reason}) async {
    final path = Uri(
      path: '$_base/${Uri.encodeComponent(id)}',
      queryParameters: {'cancelReason': ?reason},
    ).toString();
    await _auth.authorizedRequest('DELETE', path);
  }
}

final scheduleApiProvider = Provider<ScheduleApi>(
  (ref) => ScheduleApi(ref.watch(authRepositoryProvider)),
);
