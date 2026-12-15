import '../../../core/network/api_client.dart';

const adminWebOnlyMessage =
    'Tài khoản quản trị chỉ đăng nhập trên trang quản trị web.';

/// Thông báo hiển thị cho lỗi đăng nhập / xác thực; mã lỗi theo API_specs.md §2.
String authErrorMessage(Object error) {
  if (error is ApiException) {
    switch (error.code) {
      case 'ADMIN_WEB_ONLY':
        return adminWebOnlyMessage;
      case 'INVALID_CREDENTIALS':
        return 'Email hoặc mật khẩu không đúng.';
      case 'ACCOUNT_PENDING':
        return 'Tài khoản chưa xác thực email. Vui lòng thử lại sau ít phút để nhận mã mới.';
      case 'ACCOUNT_LOCKED':
        return 'Tài khoản đang bị khóa. Vui lòng liên hệ quản trị viên.';
      case 'OTP_INVALID':
        return 'Mã xác thực không đúng.';
      case 'OTP_EXPIRED':
        return 'Mã xác thực đã hết hạn, hãy gửi lại mã mới.';
      case 'OTP_ATTEMPTS_EXCEEDED':
        return 'Bạn đã nhập sai quá số lần cho phép, hãy gửi lại mã mới.';
      case 'RESET_PROOF_INVALID':
        return 'Phiên đặt lại mật khẩu đã hết hạn, vui lòng làm lại từ đầu.';
    }
    return error.message;
  }
  if (error is NetworkException) return error.toString();
  return 'Có lỗi xảy ra, vui lòng thử lại.';
}
