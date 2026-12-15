import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/theme/app_colors.dart';
import '../application/notification_providers.dart';
import 'notification_list_page.dart';

/// Chuông ở header Tổng quan (MH41) với huy hiệu số chưa đọc.
class NotificationBell extends ConsumerWidget {
  const NotificationBell({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unread = ref.watch(unreadNotificationCountProvider);
    return IconButton(
      key: const Key('notification-bell'),
      tooltip: 'Thông báo',
      onPressed: () {
        // Khi mở hộp thư, lời nhắc đã đến giờ có thể vẫn còn ở trạng thái chờ trên máy.
        ref.invalidate(notificationsProvider);
        Navigator.of(context).push(
          MaterialPageRoute<void>(builder: (_) => const NotificationListPage()),
        );
      },
      icon: Badge(
        key: const Key('notification-badge'),
        isLabelVisible: unread > 0,
        label: Text(unread > 99 ? '99+' : '$unread'),
        backgroundColor: AppColors.accentOrange,
        child: const Icon(Icons.notifications_none_rounded),
      ),
    );
  }
}
