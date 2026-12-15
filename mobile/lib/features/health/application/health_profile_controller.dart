import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/health_api.dart';
import '../data/health_models.dart';

/// Hồ sơ của user đang đăng nhập; null = chưa onboarding. Phụ thuộc trạng thái đăng nhập nên
/// đổi tài khoản hay logout là tính lại.
final healthProfileProvider =
    FutureProvider.autoDispose<HealthProfileInput?>((ref) {
      final auth = ref.watch(authControllerProvider).value;
      if (auth is! Authenticated) throw const SessionExpiredException();
      return ref.read(healthApiProvider).fetchProfile();
    }, retry: (retryCount, error) => null);

/// BMI/BMR/TDEE/mục tiêu do backend tính (`GET /health/metrics`).
final healthMetricsProvider = FutureProvider.autoDispose<HealthResult>((ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return ref.read(healthApiProvider).fetchMetrics();
}, retry: (retryCount, error) => null);
