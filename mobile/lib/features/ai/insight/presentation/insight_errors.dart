import '../../../../core/network/api_client.dart';
import '../../../../core/network/error_text.dart';

/// Thông báo tiếng Việt cho mã lỗi AI (docs/45 §11.2). [code] lấy từ `evaluationError` hoặc
/// `ApiException.code`.
String insightCodeText(String? code) => switch (code) {
  'AI_RATE_LIMITED' =>
    'Bạn đã dùng hết lượt AI hôm nay. Vui lòng thử lại vào ngày mai.',
  'AI_UNAVAILABLE' => 'AI tạm thời không dùng được, vui lòng thử lại sau.',
  'AI_DISABLED' => 'Tính năng AI đang tắt.',
  'AI_CONSENT_REQUIRED' => 'Hãy bật cá nhân hóa AI để dùng tính năng này.',
  'AI_INVALID_OUTPUT' => 'AI trả kết quả chưa hợp lệ, vui lòng thử lại.',
  'AI_REFRESH_LIMIT' => 'Bạn đã hết lượt đánh giá lại hôm nay.',
  'AI_SUGGESTION_LIMIT' => 'Bạn đã hết lượt gợi ý hôm nay.',
  'PROFILE_REQUIRED' => 'Hãy điền hồ sơ sức khỏe để dùng gợi ý của AI.',
  'SUGGESTION_ALREADY_APPLIED' => 'Gợi ý này đã được áp dụng trước đó.',
  'FOOD_INACTIVE' =>
    'Một số món trong gợi ý không còn dùng được. Hãy bấm "Tạo lại".',
  _ => 'Không lấy được dữ liệu từ AI, vui lòng thử lại.',
};

String insightErrorText(Object error) {
  if (error is NetworkException) return error.toString();
  if (error is ApiException) {
    final known = insightCodeText(error.code);
    return switch (error.code) {
      'AI_RATE_LIMITED' ||
      'AI_UNAVAILABLE' ||
      'AI_DISABLED' ||
      'AI_CONSENT_REQUIRED' ||
      'AI_INVALID_OUTPUT' ||
      'AI_REFRESH_LIMIT' ||
      'AI_SUGGESTION_LIMIT' ||
      'PROFILE_REQUIRED' ||
      'SUGGESTION_ALREADY_APPLIED' ||
      'FOOD_INACTIVE' => known,
      'VALIDATION_ERROR' =>
        error.fieldErrors.values.firstOrNull ?? error.message,
      _ => error.message,
    };
  }
  return friendlyError(error, fallback: insightCodeText(null));
}
