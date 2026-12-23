import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/number_format.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../auth/application/auth_controller.dart';
import '../../ai/consent/presentation/consent_page.dart';
import '../../auth/presentation/account_security_page.dart';
import '../../notification/presentation/notification_prefs_page.dart';
import '../../weight/application/weight_providers.dart';
import '../../auth/presentation/logout_button.dart';
import '../../exercise/presentation/equipment_selection_page.dart';
import '../../health/application/health_profile_controller.dart';
import '../../health/data/health_models.dart';
import '../../health/presentation/food_avoid_picker.dart';
import '../../health/presentation/health_profile_edit_page.dart';
import '../../health/presentation/health_result_view.dart';
import '../../weight/presentation/weight_form_sheet.dart';
import '../../weight/presentation/weight_page.dart';
import '../../weight/presentation/weight_trend_card.dart';
import '../application/progress_providers.dart';
import '../data/progress_models.dart';
import 'volume_bars.dart';

/// Tab "Cá nhân" (UAT 14): chỉ số cơ thể từ backend, chuỗi ngày tập, khối lượng 7 ngày,
/// xu hướng cân nặng 30 ngày, sửa hồ sơ sức khỏe và bảo mật tài khoản.
class ProfilePage extends ConsumerWidget {
  const ProfilePage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final auth = ref.watch(authControllerProvider).value;
    if (auth is! Authenticated) return const SizedBox.shrink();
    final metrics = ref.watch(healthMetricsProvider);
    final profile = ref.watch(healthProfileProvider).value;
    final progress = ref.watch(progressSummaryProvider);

    Future<void> refresh() async {
      ref.invalidate(healthMetricsProvider);
      ref.invalidate(healthProfileProvider);
      ref.invalidate(progressSummaryProvider);
      ref.invalidate(weightTrendProvider);
      await Future.wait([
        ref.read(progressSummaryProvider.future).catchError((_) => _empty),
        ref.read(healthMetricsProvider.future).catchError((_) => _emptyResult),
      ]);
    }

    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'HỒ SƠ CỦA BẠN',
        title: 'Cá nhân',
        actions: [GymGlassAction(child: LogoutButton())],
      ),
      body: RefreshIndicator(
        color: AppColors.primary,
        onRefresh: refresh,
        child: ListView(
          key: const Key('profile-list'),
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 32),
          children: [
            Text(
              auth.user.fullName,
              key: const Key('profile-name'),
              style: Theme.of(
                context,
              ).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w800),
            ),
            Text(auth.user.email),
            const SizedBox(height: 16),
            _section(
              context,
              title: 'Chỉ số cơ thể',
              icon: Icons.monitor_heart_outlined,
              async: metrics,
              onRetry: () => ref.invalidate(healthMetricsProvider),
              builder: (r) => Column(
                children: [
                  if (profile != null) _ProfileFacts(profile: profile),
                  const SizedBox(height: 12),
                  HealthResultView(result: r),
                ],
              ),
            ),
            const SizedBox(height: 14),
            _section(
              context,
              title: 'Chuỗi ngày tập',
              icon: Icons.local_fire_department_outlined,
              async: progress,
              onRetry: () => ref.invalidate(progressSummaryProvider),
              builder: (p) => Row(
                children: [
                  _Figure(
                    label: 'Hiện tại',
                    value: '${p.currentStreakDays} ngày',
                    valueKey: 'streak-current',
                  ),
                  _Figure(
                    label: 'Dài nhất',
                    value: '${p.longestStreakDays} ngày',
                    valueKey: 'streak-longest',
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            _section(
              context,
              title: 'Khối lượng tập 7 ngày',
              icon: Icons.bar_chart_rounded,
              async: progress,
              onRetry: () => ref.invalidate(progressSummaryProvider),
              builder: (p) => Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  VolumeBars(days: p.last7Days),
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      _Figure(
                        label: 'Khối lượng tuần',
                        value: '${formatVi(p.weekTotals.volumeKg, decimals: 0)} kg',
                        valueKey: 'week-volume',
                      ),
                      _Figure(
                        label: 'Thời gian',
                        value: '${p.weekTotals.durationMinutes} phút',
                        valueKey: 'week-duration',
                      ),
                      _Figure(
                        label: 'Buổi tập',
                        value: '${p.weekTotals.workouts}',
                        valueKey: 'week-workouts',
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            const WeightTrendCard(days: 30),
            const SizedBox(height: 10),
            Row(
              children: [
                Expanded(
                  child: FilledButton.icon(
                    key: const Key('profile-update-weight'),
                    onPressed: () => showWeightUpdate(context, ref),
                    icon: const Icon(Icons.monitor_weight_outlined, size: 20),
                    label: const Text('Cập nhật cân nặng'),
                  ),
                ),
                const SizedBox(width: 10),
                OutlinedButton(
                  key: const Key('profile-weight-history'),
                  style: OutlinedButton.styleFrom(
                    minimumSize: const Size(0, 48),
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                  ),
                  onPressed: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(builder: (_) => const WeightPage()),
                  ),
                  child: const Text('Lịch sử'),
                ),
              ],
            ),
            const SizedBox(height: 14),
            _tile(
              key: 'settings-health-edit',
              icon: Icons.edit_note_rounded,
              title: 'Sửa hồ sơ sức khỏe',
              subtitle: 'Ngày sinh, chiều cao, mục tiêu, mức hoạt động',
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const HealthProfileEditPage(),
                ),
              ),
            ),
            const SizedBox(height: 10),
            _tile(
              key: 'settings-avoid-foods',
              icon: Icons.no_food_outlined,
              title: 'Món không ăn được',
              subtitle: 'Dị ứng, kiêng; AI thực đơn sẽ tránh các món này',
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(builder: (_) => const FoodAvoidPage()),
              ),
            ),
            const SizedBox(height: 10),
            _tile(
              key: 'settings-equipment',
              icon: Icons.handyman_outlined,
              title: 'Thiết bị tập luyện',
              subtitle: 'Lọc bài tập theo dụng cụ bạn có',
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<bool>(
                  builder: (_) => const EquipmentSelectionPage(),
                ),
              ),
            ),
            const SizedBox(height: 10),
            _tile(
              key: 'settings-ai-consent',
              icon: Icons.auto_awesome_outlined,
              title: 'Cá nhân hóa AI',
              subtitle: 'Cho phép AI dùng dữ liệu của bạn để gợi ý',
              onTap: () => openConsentPage(context),
            ),
            const SizedBox(height: 10),
            _tile(
              key: 'settings-notifications',
              icon: Icons.notifications_none_rounded,
              title: 'Nhắc nhở và thông báo',
              subtitle: 'Loại nhắc, giờ yên lặng',
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const NotificationPrefsPage(),
                ),
              ),
            ),
            const SizedBox(height: 10),
            _tile(
              key: 'settings-security',
              icon: Icons.shield_outlined,
              title: 'Bảo mật tài khoản',
              subtitle: 'Đổi mật khẩu, xác thực 2 lớp',
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const AccountSecurityPage(),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  static final _empty = ProgressSummary(
    currentStreakDays: 0,
    longestStreakDays: 0,
    last7Days: const [],
    weekTotals: const WeekTotals(volumeKg: 0, durationMinutes: 0, workouts: 0),
  );
  static const _emptyResult = HealthResult(
    calculationStatus: 'INCOMPLETE',
    metrics: HealthMetrics(),
  );

  Widget _tile({
    required String key,
    required IconData icon,
    required String title,
    required String subtitle,
    required VoidCallback onTap,
  }) => GymCard(
    padding: EdgeInsets.zero,
    child: ListTile(
      key: Key(key),
      leading: Icon(icon),
      title: Text(title),
      subtitle: Text(subtitle),
      trailing: const Icon(Icons.chevron_right_rounded),
      onTap: onTap,
    ),
  );

  Widget _section<T>(
    BuildContext context, {
    required String title,
    required IconData icon,
    required AsyncValue<T> async,
    required VoidCallback onRetry,
    required Widget Function(T) builder,
  }) => GymCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GymSectionHeader(icon: icon, title: title),
        const SizedBox(height: 12),
        async.when(
          skipLoadingOnRefresh: true,
          loading: () => const Padding(
            padding: EdgeInsets.all(16),
            child: Center(child: CircularProgressIndicator()),
          ),
          error: (e, _) => Column(
            children: [
              Text(friendlyError(e, fallback: 'Không tải được dữ liệu.'), textAlign: TextAlign.center),
              TextButton.icon(
                onPressed: onRetry,
                icon: const Icon(Icons.refresh_rounded, size: 18),
                label: const Text('Thử lại'),
              ),
            ],
          ),
          data: builder,
        ),
      ],
    ),
  );
}

class _Figure extends StatelessWidget {
  const _Figure({required this.label, required this.value, this.valueKey});

  final String label;
  final String value;
  final String? valueKey;

  @override
  Widget build(BuildContext context) => Expanded(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: Theme.of(context).textTheme.bodySmall),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: Text(
            value,
            key: valueKey == null ? null : Key(valueKey!),
            maxLines: 1,
            style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16),
          ),
        ),
      ],
    ),
  );
}

class _ProfileFacts extends StatelessWidget {
  const _ProfileFacts({required this.profile});

  final HealthProfileInput profile;

  @override
  Widget build(BuildContext context) => Row(
    children: [
      _Figure(
        label: 'Cân nặng',
        value: '${formatVi(profile.currentWeightKg)} kg',
        valueKey: 'profile-weight',
      ),
      _Figure(
        label: 'Chiều cao',
        value: '${formatVi(profile.heightCm)} cm',
        valueKey: 'profile-height',
      ),
      _Figure(
        label: 'Mục tiêu',
        value: profile.targetWeightKg == null
            ? '—'
            : '${formatVi(profile.targetWeightKg!)} kg',
        valueKey: 'profile-target-weight',
      ),
    ],
  );
}
