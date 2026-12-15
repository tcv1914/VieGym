import 'package:flutter/material.dart';

import '../theme/app_colors.dart';

/// Nút trái tim dùng chung cho bài tập và món ăn. [onToggle] tự cập nhật lạc quan; lỗi
/// ném ra thì báo bằng SnackBar (trạng thái đã được hoàn tác ở lớp state).
class FavoriteButton extends StatelessWidget {
  const FavoriteButton({
    super.key,
    required this.favorite,
    required this.onToggle,
    this.compact = false,
  });

  final bool favorite;
  final Future<void> Function() onToggle;
  final bool compact;

  Future<void> _press(BuildContext context) async {
    final messenger = ScaffoldMessenger.maybeOf(context);
    try {
      await onToggle();
    } catch (_) {
      messenger
        ?..hideCurrentSnackBar()
        ..showSnackBar(
          const SnackBar(
            content: Text('Chưa lưu được Yêu thích. Vui lòng thử lại.'),
          ),
        );
    }
  }

  @override
  Widget build(BuildContext context) {
    return IconButton(
      tooltip: favorite ? 'Bỏ yêu thích' : 'Thêm vào Yêu thích',
      visualDensity: compact ? VisualDensity.compact : null,
      onPressed: () => _press(context),
      icon: AnimatedSwitcher(
        duration: const Duration(milliseconds: 160),
        child: Icon(
          favorite ? Icons.favorite_rounded : Icons.favorite_border_rounded,
          key: ValueKey(favorite),
          color: favorite ? AppColors.primary : AppColors.textTertiary,
        ),
      ),
    );
  }
}
