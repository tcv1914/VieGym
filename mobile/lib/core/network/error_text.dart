import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/data/auth_models.dart';

/// Câu lỗi tiếng Việt cho người dùng, dùng chung cho mọi màn.
///
/// ApiException / NetworkException / SessionExpiredException đã có câu tiếng Việt;
/// mọi lỗi khác (FormatException, TypeError, StateError...) không lộ chuỗi kỹ thuật.
String friendlyError(
  Object? error, {
  String fallback = 'Đã có lỗi xảy ra, vui lòng thử lại.',
}) {
  if (error is ApiException) {
    final m = error.message.trim();
    return m.isEmpty ? fallback : m;
  }
  if (error is NetworkException) return error.toString();
  if (error is SessionExpiredException) return error.message;
  return fallback;
}
