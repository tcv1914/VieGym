import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../data/consent_api.dart';

/// Consent AI hiện tại của user đang đăng nhập. Đổi tài khoản → tải lại.
final consentProvider = FutureProvider<AiConsent>((ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return ref.read(consentApiProvider).get();
});

/// Đã tự mở màn đồng ý ở tab AI Coach trong phiên này chưa (chỉ hỏi một lần mỗi phiên).
class ConsentPrompted extends Notifier<bool> {
  @override
  bool build() {
    ref.watch(authControllerProvider.select((a) => a.value));
    return false;
  }

  void mark() => state = true;
}

final consentPromptedProvider = NotifierProvider<ConsentPrompted, bool>(
  ConsentPrompted.new,
);
