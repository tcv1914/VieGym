import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/dashboard_api.dart';
import '../data/dashboard_models.dart';

/// Khóa gồm user và ngày: dữ liệu tài khoản trước không bao giờ là "giá trị cũ" của tài khoản
/// sau. Các màn ghi dữ liệu gọi `ref.invalidate(dashboardProvider)` để tính lại.
typedef DashboardKey = ({String userId, DateTime date});

final dashboardProvider = FutureProvider.autoDispose
    .family<Dashboard, DashboardKey>((ref, key) {
      final auth = ref.watch(authControllerProvider).value;
      if (auth is! Authenticated || auth.user.id != key.userId) {
        throw const SessionExpiredException();
      }
      return ref.read(dashboardApiProvider).get(key.date);
    }, retry: (retryCount, error) => null);
