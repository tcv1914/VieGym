import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../features/auth/application/auth_controller.dart';

/// Trạng thái yêu thích người dùng vừa đổi trong phiên, dùng chung cho danh sách, tab
/// Yêu thích và màn chi tiết. Màn hình hiển thị `overrides[id] ?? giá trị từ API`.
///
/// [toggle] cập nhật lạc quan ngay, gửi API; lỗi → trả về giá trị cũ và ném lại lỗi để
/// màn hình báo cho người dùng.
abstract class FavoriteOverrides extends Notifier<Map<String, bool>> {
  final _pending = <String>{};

  Future<void> send(String id, bool favorite);

  /// Gọi sau khi server xác nhận (vd. làm mới tab Yêu thích).
  void onSaved() {}

  @override
  Map<String, bool> build() {
    // Đổi tài khoản / đăng xuất: bỏ trạng thái của phiên trước.
    ref.watch(authControllerProvider.select((a) => a.value));
    _pending.clear();
    return const {};
  }

  bool isFavorite(String id, bool fromApi) => state[id] ?? fromApi;

  /// Trả giá trị mới. Bấm liên tục khi request trước chưa xong → bỏ qua.
  Future<bool> toggle(String id, bool current) async {
    if (!_pending.add(id)) return current;
    final next = !current;
    final had = state.containsKey(id);
    final previous = state[id];
    state = {...state, id: next};
    try {
      await send(id, next);
      if (ref.mounted) onSaved();
      return next;
    } catch (_) {
      if (ref.mounted) {
        final rolled = {...state};
        if (had) {
          rolled[id] = previous!;
        } else {
          rolled.remove(id);
        }
        state = rolled;
      }
      rethrow;
    } finally {
      _pending.remove(id);
    }
  }
}
