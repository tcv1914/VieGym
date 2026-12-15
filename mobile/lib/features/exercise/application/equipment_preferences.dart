import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/catalog_models.dart';
import '../data/exercise_api.dart';

/// `GET /preferences/equipment` cho màn chọn thiết bị.
final equipmentPreferencesProvider =
    FutureProvider.autoDispose<EquipmentPreferences>((ref) {
      final auth = ref.watch(authControllerProvider).value;
      if (auth is! Authenticated) throw const SessionExpiredException();
      return ref.read(exerciseApiProvider).equipmentPreferences();
    }, retry: (retryCount, error) => null);

/// Đã tự mở màn chọn thiết bị trong phiên này chưa: bỏ qua thì không hỏi lại tới lần
/// đăng nhập/mở app sau. Đổi tài khoản → đặt lại.
class EquipmentOnboardingPrompted extends Notifier<bool> {
  @override
  bool build() {
    ref.watch(authControllerProvider.select((a) => a.value));
    return false;
  }

  /// Trả true nếu lần này được phép hỏi (và đánh dấu đã hỏi).
  bool claim() {
    if (state) return false;
    state = true;
    return true;
  }
}

final equipmentOnboardingPromptedProvider =
    NotifierProvider<EquipmentOnboardingPrompted, bool>(
      EquipmentOnboardingPrompted.new,
    );
