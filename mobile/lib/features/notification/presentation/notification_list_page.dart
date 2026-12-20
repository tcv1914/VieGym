import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/schedule/presentation/schedule_detail_page.dart';
import '../../workout/workout_widgets.dart';
import '../application/notification_providers.dart';
import '../data/notification_models.dart';
import 'notification_prefs_page.dart';

final _scheduleRoute = RegExp(r'^/workout/schedule/([^/]+)$');

/// Chọn màn đích theo `payload.route`; route không khớp → null (bỏ qua, chỉ đánh dấu đã đọc).
Widget? notificationTarget(String? route) {
  if (route == null) return null;
  final m = _scheduleRoute.firstMatch(route);
  if (m != null) return ScheduleDetailPage(id: m.group(1)!);
  return null;
}

IconData _icon(NotificationType t) => switch (t) {
  NotificationType.workoutReminder => Icons.fitness_center_rounded,
  NotificationType.hydration => Icons.water_drop_outlined,
  NotificationType.progress => Icons.emoji_events_outlined,
  NotificationType.system => Icons.info_outline_rounded,
};

String _when(AppNotification n) {
  final t = n.sentAt ?? n.scheduledAt ?? n.createdAt;
  return '${hhmm(t.hour, t.minute)} · ${viDate(t)}';
}

/// Danh sách thông báo: chạm = đánh dấu đã đọc (+ mở màn đích nếu có), vuốt để xóa.
class NotificationListPage extends ConsumerWidget {
  const NotificationListPage({super.key});

  Future<void> _run(
    BuildContext context,
    Future<void> Function() action,
  ) async {
    try {
      await action();
    } catch (e) {
      if (context.mounted) showSnack(context, friendlyError(e));
    }
  }

  Future<void> _open(
    BuildContext context,
    WidgetRef ref,
    AppNotification n,
  ) async {
    final target = notificationTarget(n.route);
    final controller = ref.read(notificationsProvider.notifier);
    await _run(context, () => controller.markRead(n.id));
    if (target != null && context.mounted) {
      await Navigator.of(
        context,
      ).push(MaterialPageRoute<void>(builder: (_) => target));
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(notificationsProvider);
    final controller = ref.read(notificationsProvider.notifier);
    final state = async.value;

    final Widget body;
    if (state == null) {
      body = async.hasError
          ? ErrorRetry(error: async.error!, onRetry: controller.reload)
          : const Center(child: CircularProgressIndicator());
    } else if (state.items.isEmpty) {
      body = const GymStateView(
        icon: Icons.notifications_none_rounded,
        message: 'Chưa có thông báo nào.',
      );
    } else {
      body = RefreshIndicator(
        color: AppColors.primary,
        onRefresh: controller.reload,
        child: ListView.separated(
          key: const Key('notification-list'),
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 32),
          itemCount: state.items.length,
          separatorBuilder: (_, _) => const SizedBox(height: 10),
          itemBuilder: (context, i) {
            final n = state.items[i];
            return Dismissible(
              key: ValueKey('dismiss-${n.id}'),
              direction: DismissDirection.endToStart,
              background: Container(
                alignment: Alignment.centerRight,
                padding: const EdgeInsets.only(right: 20),
                decoration: BoxDecoration(
                  color: AppColors.error,
                  borderRadius: BorderRadius.circular(20),
                ),
                child: const Icon(Icons.delete_outline, color: Colors.white),
              ),
              confirmDismiss: (_) async {
                try {
                  await controller.deleteRemote(n.id);
                  return true;
                } catch (e) {
                  if (context.mounted) showSnack(context, friendlyError(e));
                  return false;
                }
              },
              onDismissed: (_) => controller.forget(n.id),
              child: GymCard(
                cardKey: Key('notification-${n.id}'),
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: Icon(_icon(n.type), color: AppColors.primary),
                  title: Text(
                    n.title,
                    style: TextStyle(
                      fontWeight: n.isRead ? FontWeight.w500 : FontWeight.w800,
                    ),
                  ),
                  subtitle: Text('${n.content}\n${_when(n)}'),
                  isThreeLine: true,
                  trailing: n.isRead
                      ? null
                      : Container(
                          key: Key('notification-unread-${n.id}'),
                          width: 10,
                          height: 10,
                          decoration: const BoxDecoration(
                            color: AppColors.primary,
                            shape: BoxShape.circle,
                          ),
                        ),
                  onTap: () => _open(context, ref, n),
                ),
              ),
            );
          },
        ),
      );
    }

    return GymScaffold(
      appBar: GymAppBar(
        eyebrow: state != null && state.unreadCount > 0
            ? '${state.unreadCount} CHƯA ĐỌC'
            : null,
        title: 'Thông báo',
        actions: [
          GymGlassAction(
            child: IconButton(
              key: const Key('notification-read-all'),
              tooltip: 'Đánh dấu đã đọc hết',
              onPressed: state == null || state.unreadCount == 0
                  ? null
                  : () => _run(context, controller.readAll),
              icon: const Icon(Icons.done_all_rounded),
            ),
          ),
          GymGlassAction(
            child: IconButton(
              key: const Key('notification-settings'),
              tooltip: 'Cài đặt nhắc nhở',
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const NotificationPrefsPage(),
                ),
              ),
              icon: const Icon(Icons.tune_rounded),
            ),
          ),
        ],
      ),
      body: body,
    );
  }
}
