import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/weight_api.dart';
import '../data/weight_models.dart';

String? _userId(Ref ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return auth.user.id;
}

/// Lịch sử cân (mới nhất trước). Phụ thuộc user nên không lộ dữ liệu tài khoản trước.
final weightLogsProvider = FutureProvider.autoDispose<List<WeightLog>>((ref) {
  _userId(ref);
  return ref.read(weightApiProvider).list();
}, retry: (retryCount, error) => null);

/// Xu hướng cân nặng 7/14/30 ngày.
final weightTrendProvider = FutureProvider.autoDispose
    .family<WeightTrend, int>((ref, days) {
      _userId(ref);
      return ref.read(weightApiProvider).trend(days: days);
    }, retry: (retryCount, error) => null);
