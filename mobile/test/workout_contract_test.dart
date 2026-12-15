import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/workout/analytics/data/analytics_models.dart';
import 'package:mobile/features/workout/calendar/data/calendar_models.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/program/data/program_models.dart';
import 'package:mobile/features/workout/session/application/session_draft.dart';
import 'package:mobile/features/workout/session/data/session_models.dart';

import 'workout_session_support.dart';

Map<String, dynamic> _ex(String id, {bool hidden = false}) => {
  'id': id,
  'sortOrder': 1,
  'exerciseId': 'x$id',
  'exerciseName': 'Bài $id',
  'hidden': hidden,
  'exerciseActive': !hidden,
  'targetSets': 3,
  'restSeconds': 60,
};

/// Khớp hợp đồng backend (docs/53): các trường mà mobile từng đoán sai.
void main() {
  test('Giáo án: warnings[] cấp giáo án gắn vào đúng bài theo field', () {
    final detail = ProgramDetail.fromJson({
      'id': 'p1',
      'name': 'PPL',
      'status': 'ACTIVE',
      'version': 2,
      'days': [
        {
          'id': 'd1',
          'dayNumber': 1,
          'name': 'Push',
          'exercises': [_ex('a'), _ex('b', hidden: true)],
        },
      ],
      'warnings': [
        {
          'field': 'days[0].exercises[1].exerciseId',
          'code': 'EXERCISE_HIDDEN',
          'message': 'Bài đã bị ẩn',
        },
      ],
    });
    final ex = detail.days.single.exercises;
    expect(ex[0].warning, isNull);
    expect(ex[1].warning, 'Bài đã bị ẩn');
    expect(ex[1].exerciseActive, isFalse);
  });

  test('Danh sách log: workoutDate lấy từ server, không suy từ giờ máy', () {
    final s = LogSummary.fromJson({
      'id': 'l1',
      'title': 'Push',
      'workoutDate': '2026-12-14',
      'completedAt': '2026-12-14T17:30:00Z',
    });
    expect(s.workoutDate, DateTime.utc(2026, 12, 14));
  });

  test('Lịch tháng: summary có missedCount', () {
    final s = CalendarSummary.fromJson({'workoutDays': 1, 'missedCount': 3});
    expect(s.missedCount, 3);
  });

  test('Analytics: completion.rate là 0..1 (1.0 = 100%, 0.5 = 50%)', () {
    expect(
      AnalyticsCompletion.fromJson({'completed': 1, 'eligible': 1, 'rate': 1}).percent,
      100,
    );
    expect(
      AnalyticsCompletion.fromJson({'completed': 1, 'eligible': 2, 'rate': 0.5}).percent,
      50,
    );
    expect(
      AnalyticsCompletion.fromJson({'completed': 0, 'eligible': 0, 'rate': null}).percent,
      0,
    );
  });

  test('Lỗi 422 finish: chỉ số theo body đã gửi được đổi về chỉ số trên màn hình', () {
    final session = WorkoutSession.fromJson(sessionJson());
    final draft = SessionDraft.fromSession(session);
    // Hiệp 0 để trống chưa tick bị bỏ; hiệp 1 được gửi thành sets[0].
    draft.exercises.first.sets[0]
      ..reps = ''
      ..done = false;
    draft.exercises.first.sets[1].done = true;
    final mapped = draft.mapServerErrors(session, {
      'exercises[0].sets[0].setNumber': 'Số thứ tự hiệp không hợp lệ',
      'exercises[0].sets[0].weightKg': 'Tạ sai',
    });
    expect(mapped['exercises[0].sets[1].reps'], 'Số thứ tự hiệp không hợp lệ');
    expect(mapped['exercises[0].sets[1].weightKg'], 'Tạ sai');
  });
}
