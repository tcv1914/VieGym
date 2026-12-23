import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../data/progress_api.dart';
import '../data/progress_models.dart';

ProgressApi _api(Ref ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return ref.read(progressApiProvider);
}

/// Kỷ lục hiện tại của user, mới lập gần nhất trước (server sắp). Phụ thuộc phiên đăng nhập.
final workoutRecordsProvider = FutureProvider.autoDispose<List<WorkoutRecord>>(
  (ref) => _api(ref).records(),
  retry: (retryCount, error) => null,
);

/// Khoảng ngày của biểu đồ: [days] ngày kết thúc ở [to] (đóng cả hai đầu).
class ProgressQuery {
  const ProgressQuery(this.exerciseId, this.days, this.to);

  final String exerciseId;
  final int days;
  final DateTime to;

  DateTime get from => addDays(to, -(days - 1));

  @override
  bool operator ==(Object other) =>
      other is ProgressQuery &&
      other.exerciseId == exerciseId &&
      other.days == days &&
      other.to == to;

  @override
  int get hashCode => Object.hash(exerciseId, days, to);
}

final exerciseProgressProvider = FutureProvider.autoDispose
    .family<ExerciseProgress, ProgressQuery>(
      (ref, q) => _api(ref).progress(q.exerciseId, from: q.from, to: q.to),
      retry: (retryCount, error) => null,
    );
