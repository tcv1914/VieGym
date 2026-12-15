import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../data/analytics_api.dart';
import '../data/analytics_models.dart';

AnalyticsApi _api(Ref ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return ref.read(analyticsApiProvider);
}

/// Bộ lọc đang chọn của MH28.
class AnalyticsRangeController extends Notifier<AnalyticsRange> {
  @override
  AnalyticsRange build() => AnalyticsRange.week;

  void select(AnalyticsRange range) => state = range;
}

final analyticsRangeProvider =
    NotifierProvider<AnalyticsRangeController, AnalyticsRange>(
      AnalyticsRangeController.new,
    );

final analyticsProvider = FutureProvider.autoDispose
    .family<Analytics, AnalyticsRange>(
      (ref, range) => _api(ref).analytics(range),
      retry: (retryCount, error) => null,
    );

final recoveryProvider = FutureProvider.autoDispose<List<MuscleRecovery>>(
  (ref) => _api(ref).recovery(),
  retry: (retryCount, error) => null,
);
