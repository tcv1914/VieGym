import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/ui/gym_ui.dart';
import '../../../auth/application/auth_controller.dart';
import '../application/session_controller.dart';
import '../data/session_api.dart';
import '../data/session_models.dart';
import '../../workout_widgets.dart';
import 'live_session_page.dart';

/// Buổi đang tập trên server (null nếu không có). Lỗi mạng coi như không có để không
/// chặn màn lịch; người dùng kéo làm mới là hỏi lại.
final activeSessionProvider = FutureProvider.autoDispose<WorkoutSession?>((ref) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) return null;
  return ref.read(sessionApiProvider).active();
}, retry: (retryCount, error) => null);

/// Mở app: nếu server báo còn buổi đang tập thì nạp nháp cục bộ và vào thẳng màn tập.
/// Mọi lỗi bị bỏ qua (không chặn việc vào app).
Future<void> maybeResumeActiveSession(BuildContext context, WidgetRef ref) async {
  try {
    final found = await ref.read(liveSessionProvider.notifier).restore();
    if (found && context.mounted) {
      await Navigator.of(context).push(
        MaterialPageRoute(builder: (_) => const LiveSessionPage()),
      );
    } else if (!found &&
        context.mounted &&
        ref.read(liveSessionProvider.notifier).droppedExpiredDraft) {
      showSnack(
        context,
        'Buổi tập đã hết hạn (quá 4 giờ), số liệu nháp không được lưu.',
      );
    }
  } catch (_) {}
}

class ActiveSessionBanner extends ConsumerStatefulWidget {
  const ActiveSessionBanner({super.key});

  @override
  ConsumerState<ActiveSessionBanner> createState() =>
      _ActiveSessionBannerState();
}

class _ActiveSessionBannerState extends ConsumerState<ActiveSessionBanner> {
  bool _busy = false;

  Future<void> _resume(WorkoutSession active) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await ref.read(liveSessionProvider.notifier).adopt(active);
      if (!mounted) return;
      await Navigator.of(context).push(
        MaterialPageRoute(builder: (_) => const LiveSessionPage()),
      );
      ref.invalidate(activeSessionProvider);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final active = ref.watch(activeSessionProvider).value;
    if (active == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: GymCard(
        cardKey: const Key('active-session-banner'),
        borderColor: GymColors.vibrantGreen,
        padding: const EdgeInsets.all(14),
        child: Row(
          children: [
            const Icon(Icons.play_circle_fill_rounded,
                color: GymColors.vibrantGreen, size: 32),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                'Bạn đang có buổi tập dở: ${active.title}',
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
            FilledButton(
              key: const Key('active-session-resume'),
              onPressed: _busy ? null : () => _resume(active),
              child: const Text('Tiếp tục'),
            ),
          ],
        ),
      ),
    );
  }
}
