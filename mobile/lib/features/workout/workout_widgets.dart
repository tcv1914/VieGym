import 'package:flutter/material.dart';

import '../../core/network/api_client.dart';
import '../../core/network/error_text.dart';
import '../../core/ui/gym_ui.dart';
import 'log/presentation/log_format.dart';

/// Biểu tượng + thông điệp + nút tùy chọn, cho trạng thái rỗng/lỗi.
class StatusMessage extends StatelessWidget {
  const StatusMessage({
    super.key,
    required this.icon,
    required this.text,
    this.action,
    this.accent = GymColors.vibrantGreen,
  });

  final IconData icon;
  final String text;
  final Widget? action;
  final Color accent;

  @override
  Widget build(BuildContext context) {
    return GymStateView(
      icon: icon,
      message: text,
      accent: accent,
      action: action,
    );
  }
}

class ErrorRetry extends StatelessWidget {
  const ErrorRetry({super.key, required this.error, required this.onRetry});

  final Object error;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) => StatusMessage(
    icon: Icons.error_outline_rounded,
    accent: Theme.of(context).colorScheme.error,
    text: friendlyError(error),
    action: FilledButton.tonalIcon(
      onPressed: onRetry,
      icon: const Icon(Icons.refresh_rounded, size: 18),
      label: const Text('Thử lại'),
    ),
  );
}

/// Lỗi của thao tác tạo mới. Mất mạng giữa chừng thì server có thể đã ghi: không tự gửi lại,
/// nhắc người dùng tải lại để kiểm tra (chưa có Idempotency-Key, docs/16 §6).
String createErrorText(Object error) => error is NetworkException
    ? 'Không rõ yêu cầu đã tới máy chủ chưa. Hãy tải lại danh sách để kiểm tra trước khi gửi lại.'
    : friendlyError(error);

/// Sau khung hình kế tiếp, cuộn tới ô nhập đầu tiên đang hiện lỗi (theo thứ tự trên màn hình).
void scrollToFirstError(BuildContext context) {
  WidgetsBinding.instance.addPostFrameCallback((_) {
    if (!context.mounted) return;
    Element? found;
    void visit(Element e) {
      if (found != null) return;
      final w = e.widget;
      if (w is InputDecorator && w.decoration.errorText != null) {
        found = e;
        return;
      }
      e.visitChildren(visit);
    }

    (context as Element).visitChildren(visit);
    final target = found;
    if (target != null && target.mounted) {
      Scrollable.ensureVisible(
        target,
        alignment: 0.2,
        duration: const Duration(milliseconds: 250),
        curve: Curves.easeOut,
      );
    }
  });
}

void showSnack(BuildContext context, String text) {
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(content: Text(text)));
}

/// "3 hiệp × 10 lần · nghỉ 90 giây"; có mức tạ: "3 hiệp × 10 lần · 20 kg · nghỉ 90 giây".
String planText(
  int sets,
  int? reps,
  int restSeconds, {
  double? weightKg,
  int? repsMax,
  int? durationSeconds,
}) {
  final work = durationSeconds != null
      ? '$sets hiệp × $durationSeconds giây'
      : (repsMax != null && reps != null && repsMax != reps)
      ? '$sets hiệp × $reps–$repsMax lần'
      : '$sets hiệp × ${reps ?? 0} lần';
  return '$work · '
      '${weightKg == null ? '' : '${kgText(weightKg)} kg · '}'
      'nghỉ $restSeconds giây';
}

/// Nút có vòng tải khi đang gửi; [onPressed] null khi bận để không gửi lặp.
class BusyButton extends StatelessWidget {
  const BusyButton({
    super.key,
    required this.busy,
    required this.onPressed,
    required this.label,
    this.icon,
    this.compact = false,
    this.minHeight,
  });

  final bool busy;
  final VoidCallback? onPressed;
  final String label;
  final IconData? icon;
  final bool compact;

  /// Chiều cao tối thiểu (vd. 48 cho nút trên thanh tiêu đề); mặc định theo [compact].
  final double? minHeight;

  @override
  Widget build(BuildContext context) => FilledButton.icon(
    style: FilledButton.styleFrom(
      backgroundColor: compact ? GymColors.accentLime : GymColors.vibrantGreen,
      foregroundColor: compact ? GymColors.heroDark : Colors.white,
      minimumSize: compact
          ? Size(0, minHeight ?? 38)
          : const Size.fromHeight(50),
      padding: compact ? const EdgeInsets.symmetric(horizontal: 14) : null,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(compact ? 12 : 14),
      ),
      textStyle: TextStyle(
        fontWeight: FontWeight.w800,
        fontSize: compact ? 13.5 : 15.5,
      ),
    ),
    onPressed: busy ? null : onPressed,
    icon: busy
        ? SizedBox.square(
            dimension: 18,
            child: CircularProgressIndicator(
              strokeWidth: 2.2,
              color: compact ? GymColors.heroDark : Colors.white,
            ),
          )
        : Icon(icon ?? Icons.check_rounded, size: compact ? 18 : 20),
    label: Text(label),
  );
}
