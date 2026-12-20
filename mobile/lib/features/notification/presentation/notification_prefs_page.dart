import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/error_text.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/workout_widgets.dart';
import '../application/notification_providers.dart';
import '../data/notification_api.dart';
import '../data/notification_models.dart';

/// Cài đặt nhắc nhở: bật/tắt từng loại + giờ yên lặng. Lưu bằng `PUT /notifications/preferences`.
/// Nhắc uống nước dùng cờ [NotificationPrefs.mealEnabled] (docs/54 §6 câu 3).
class NotificationPrefsPage extends ConsumerStatefulWidget {
  const NotificationPrefsPage({super.key});

  @override
  ConsumerState<NotificationPrefsPage> createState() =>
      _NotificationPrefsPageState();
}

class _NotificationPrefsPageState extends ConsumerState<NotificationPrefsPage> {
  NotificationPrefs? _draft;
  bool _saving = false;

  Future<void> _pickTime(bool start) async {
    final d = _draft!;
    final current = start ? d.quietHoursStart : d.quietHoursEnd;
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay(
        hour: int.parse(current.substring(0, 2)),
        minute: int.parse(current.substring(3, 5)),
      ),
    );
    if (picked == null || !mounted) return;
    final text =
        '${picked.hour.toString().padLeft(2, '0')}:${picked.minute.toString().padLeft(2, '0')}';
    setState(
      () => _draft = start
          ? d.copyWith(quietHoursStart: text)
          : d.copyWith(quietHoursEnd: text),
    );
  }

  Future<void> _save() async {
    setState(() => _saving = true);
    try {
      await ref.read(notificationApiProvider).savePreferences(_draft!);
      ref.invalidate(notificationPrefsProvider);
      await ref.read(notificationsProvider.notifier).reload();
      if (!mounted) return;
      showSnack(context, 'Đã lưu cài đặt nhắc nhở.');
      Navigator.of(context).pop();
    } catch (e) {
      if (mounted) showSnack(context, friendlyError(e));
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final async = ref.watch(notificationPrefsProvider);
    final loaded = async.value;
    if (_draft == null && loaded != null) _draft = loaded;
    final d = _draft;

    Widget switchTile(
      String key,
      String title,
      String subtitle,
      bool value,
      NotificationPrefs Function(bool) update,
    ) => SwitchListTile(
      key: Key(key),
      title: Text(title),
      subtitle: Text(subtitle),
      value: value,
      onChanged: (v) => setState(() => _draft = update(v)),
    );

    final Widget body;
    if (d == null) {
      body = async.hasError
          ? ErrorRetry(
              error: async.error!,
              onRetry: () => ref.invalidate(notificationPrefsProvider),
            )
          : const Center(child: CircularProgressIndicator());
    } else {
      body = ListView(
        key: const Key('notification-prefs-list'),
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 32),
        children: [
          GymCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                switchTile(
                  'pref-workout',
                  'Nhắc tập luyện',
                  'Trước giờ buổi tập đã lên lịch',
                  d.workoutEnabled,
                  (v) => d.copyWith(workoutEnabled: v),
                ),
                switchTile(
                  'pref-meal',
                  'Nhắc bữa ăn và uống nước',
                  'Ghi bữa ăn, uống nước trong ngày',
                  d.mealEnabled,
                  (v) => d.copyWith(mealEnabled: v),
                ),
                switchTile(
                  'pref-weight',
                  'Nhắc cập nhật cân nặng',
                  'Mặc định tắt',
                  d.weightEnabled,
                  (v) => d.copyWith(weightEnabled: v),
                ),
                switchTile(
                  'pref-recommendation',
                  'Gợi ý từ AI',
                  'Chỉ gửi khi bạn đã bật cá nhân hóa AI',
                  d.recommendationEnabled,
                  (v) => d.copyWith(recommendationEnabled: v),
                ),
                switchTile(
                  'pref-weekly',
                  'Tổng kết tuần',
                  'Mặc định tắt',
                  d.weeklyReviewEnabled,
                  (v) => d.copyWith(weeklyReviewEnabled: v),
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          GymCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                const ListTile(
                  title: Text(
                    'Giờ yên lặng',
                    style: TextStyle(fontWeight: FontWeight.w700),
                  ),
                  subtitle: Text('Nhắc trong khoảng này sẽ được gửi sau khi hết giờ yên lặng'),
                ),
                ListTile(
                  key: const Key('pref-quiet-start'),
                  title: const Text('Bắt đầu'),
                  trailing: Text(d.quietHoursStart),
                  onTap: () => _pickTime(true),
                ),
                ListTile(
                  key: const Key('pref-quiet-end'),
                  title: const Text('Kết thúc'),
                  trailing: Text(d.quietHoursEnd),
                  onTap: () => _pickTime(false),
                ),
              ],
            ),
          ),
          const SizedBox(height: 18),
          FilledButton(
            key: const Key('pref-save'),
            onPressed: _saving ? null : _save,
            child: Text(_saving ? 'Đang lưu…' : 'Lưu'),
          ),
        ],
      );
    }

    return GymScaffold(
      appBar: const GymAppBar(title: 'Cài đặt nhắc nhở'),
      body: body,
    );
  }
}
