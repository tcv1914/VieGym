import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../app/home_tab.dart';
import '../../../core/format/date_format.dart';
import '../../../core/format/number_format.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../ai/insight/application/insight_providers.dart';
import '../../ai/insight/presentation/health_coach_card.dart';
import '../../auth/application/auth_controller.dart';
import '../../health/application/health_profile_controller.dart';
import '../../notification/application/notification_providers.dart';
import '../../notification/presentation/notification_bell.dart';
import '../../onboarding/presentation/onboarding_flow.dart';
import '../../workout/workout_widgets.dart';
import '../application/dashboard_providers.dart';
import '../data/dashboard_models.dart';

/// Cùng màu "vượt mục tiêu" với trang Thực đơn.
const _overColor = Color(0xFFE5532D);

String _kcal(double v) => '${formatVi(v, decimals: 0)} kcal';

/// Tab "Tổng quan" (UAT 9): lời chào, dinh dưỡng hôm nay, tập luyện, cơ thể. Mọi số do
/// `GET /dashboard` trả; thiếu dữ liệu → trạng thái trống kèm hành động, không số giả.
class DashboardPage extends ConsumerStatefulWidget {
  const DashboardPage({super.key});

  @override
  ConsumerState<DashboardPage> createState() => _DashboardPageState();
}

class _DashboardPageState extends ConsumerState<DashboardPage> {
  late DateTime _day = today();
  AppLifecycleListener? _listener;

  @override
  void initState() {
    super.initState();
    _listener = AppLifecycleListener(onResume: _onResume);
  }

  @override
  void dispose() {
    _listener?.dispose();
    super.dispose();
  }

  /// Quay lại app: sang ngày mới thì đổi ngày (khóa dashboard mới → tải lại); luôn tải lại thông báo.
  void _onResume() {
    if (!mounted) return;
    final now = today();
    if (now != _day) {
      setState(() => _day = now);
    } else {
      ref.invalidate(dashboardProvider);
    }
    ref.read(notificationsProvider.notifier).reload();
  }

  @override
  Widget build(BuildContext context) {
    final auth = ref.watch(authControllerProvider).value;
    if (auth is! Authenticated) return const SizedBox.shrink();
    final key = (userId: auth.user.id, date: _day);
    final async = ref.watch(dashboardProvider(key));
    final data = async.value;

    Future<void> refresh() async {
      ref.invalidate(dashboardProvider(key));
      ref.invalidate(healthInsightProvider);
      ref.read(notificationsProvider.notifier).reload();
      try {
        await ref.read(dashboardProvider(key).future);
      } catch (_) {
        // Lỗi đã hiện trên màn.
      }
    }

    final Widget body;
    if (data == null) {
      body = async.hasError
          ? ErrorRetry(error: async.error!, onRetry: refresh)
          : const Center(child: CircularProgressIndicator());
    } else {
      body = RefreshIndicator(
        onRefresh: refresh,
        color: AppColors.primary,
        child: ListView(
          key: const Key('dashboard-list'),
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
          children: [
            if (async.hasError) ...[
              Text(
                'Không tải lại được, đang hiển thị dữ liệu cũ. ${friendlyError(async.error, fallback: '')}'.trim(),
                key: const Key('dashboard-stale'),
                style: const TextStyle(color: AppColors.warning),
              ),
              const SizedBox(height: 10),
            ],
            _NutritionCard(data: data),
            const SizedBox(height: 14),
            _WorkoutCard(data: data),
            const SizedBox(height: 14),
            _BodyCard(data: data),
            const SizedBox(height: 14),
            const HealthCoachCard(),
          ],
        ),
      );
    }

    return GymScaffold(
      appBar: GymAppBar(
        eyebrow: '${viWeekday(_day)}, ${viDate(_day)}'.toUpperCase(),
        title: 'Xin chào, ${auth.user.fullName}',
        actions: const [GymGlassAction(child: NotificationBell())],
      ),
      body: body,
    );
  }
}

class _EmptyState extends StatelessWidget {
  const _EmptyState({
    required this.message,
    required this.actionLabel,
    required this.onAction,
    required this.keyName,
  });

  final String message;
  final String actionLabel;
  final VoidCallback onAction;
  final String keyName;

  @override
  Widget build(BuildContext context) => Column(
    key: Key(keyName),
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Text(message),
      const SizedBox(height: 10),
      FilledButton.tonal(onPressed: onAction, child: Text(actionLabel)),
    ],
  );
}

class _Card extends StatelessWidget {
  const _Card({
    required this.cardKey,
    required this.icon,
    required this.title,
    required this.child,
  });

  final String cardKey;
  final IconData icon;
  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) => GymCard(
    cardKey: Key(cardKey),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GymSectionHeader(icon: icon, title: title),
        const SizedBox(height: 14),
        child,
      ],
    ),
  );
}

/// HEALTH_PROFILE thiếu → mở lại onboarding rồi tải lại dashboard.
void _openOnboarding(BuildContext context, WidgetRef ref) {
  Navigator.of(context).push(
    MaterialPageRoute<void>(
      builder: (ctx) => OnboardingFlow(
        onFinished: () {
          ref.invalidate(dashboardProvider);
          ref.invalidate(healthProfileProvider);
          ref.invalidate(healthMetricsProvider);
          Navigator.of(ctx).pop();
        },
      ),
    ),
  );
}

class _NutritionCard extends ConsumerWidget {
  const _NutritionCard({required this.data});

  final Dashboard data;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final n = data.nutrition;
    final target = n.target;
    final consumed = n.consumed;
    final remaining = n.remaining;
    final Widget child;
    if (data.missing(MissingData.healthProfile) || target == null) {
      child = _EmptyState(
        keyName: 'dashboard-empty-health',
        message:
            'Hoàn thành hồ sơ sức khỏe để VieGym tính mục tiêu dinh dưỡng cho bạn.',
        actionLabel: 'Hoàn thành hồ sơ',
        onAction: () => _openOnboarding(context, ref),
      );
    } else {
      final left = remaining?.caloriesKcal ?? (target.caloriesKcal - (consumed?.caloriesKcal ?? 0));
      child = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              _Number(
                label: 'Mục tiêu',
                value: _kcal(target.caloriesKcal),
                keyName: 'nutrition-target',
              ),
              _Number(
                label: 'Đã ăn',
                value: _kcal(consumed?.caloriesKcal ?? 0),
                keyName: 'nutrition-consumed',
              ),
              _Number(
                label: left < 0 ? 'Vượt' : 'Còn lại',
                value: _kcal(left.abs()),
                keyName: 'nutrition-remaining',
              ),
            ],
          ),
          const SizedBox(height: 14),
          _MacroBar(
            label: 'Đạm',
            consumed: consumed?.proteinG ?? 0,
            target: target.proteinG,
            keyName: 'macro-protein',
          ),
          _MacroBar(
            label: 'Tinh bột',
            consumed: consumed?.carbsG ?? 0,
            target: target.carbsG,
            keyName: 'macro-carbs',
          ),
          _MacroBar(
            label: 'Chất béo',
            consumed: consumed?.fatG ?? 0,
            target: target.fatG,
            keyName: 'macro-fat',
          ),
          if (data.missing(MissingData.mealPlan) || !n.hasMealPlan) ...[
            const SizedBox(height: 8),
            _EmptyState(
              keyName: 'dashboard-empty-meal',
              message: 'Hôm nay bạn chưa có thực đơn.',
              actionLabel: 'Lập thực đơn',
              onAction: () {
                ref
                    .read(nutritionTabProvider.notifier)
                    .select(NutritionTab.mealPlan);
                ref.read(homeTabProvider.notifier).select(HomeTab.nutrition);
              },
            ),
          ],
        ],
      );
    }
    return _Card(
      cardKey: 'dashboard-nutrition',
      icon: Icons.restaurant_outlined,
      title: 'Dinh dưỡng hôm nay',
      child: child,
    );
  }
}

class _Number extends StatelessWidget {
  const _Number({
    required this.label,
    required this.value,
    required this.keyName,
  });

  final String label;
  final String value;
  final String keyName;

  @override
  Widget build(BuildContext context) => Expanded(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          label,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: Theme.of(context).textTheme.bodySmall,
        ),
        FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: Text(
            value,
            key: Key(keyName),
            style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
          ),
        ),
      ],
    ),
  );
}

class _MacroBar extends StatelessWidget {
  const _MacroBar({
    required this.label,
    required this.consumed,
    required this.target,
    required this.keyName,
  });

  final String label;
  final double consumed;
  final double target;
  final String keyName;

  @override
  Widget build(BuildContext context) {
    final ratio = target <= 0 ? 0.0 : (consumed / target).clamp(0.0, 1.0);
    final over = target > 0 && consumed > target;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: Text(label)),
              Text(
                '${formatVi(consumed, decimals: 0)} / ${formatVi(target, decimals: 0)} g',
                key: Key('$keyName-text'),
                style: Theme.of(context).textTheme.bodySmall?.copyWith(
                  color: over ? _overColor : null,
                  fontWeight: over ? FontWeight.w700 : null,
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: LinearProgressIndicator(
              key: Key(keyName),
              value: ratio,
              minHeight: 7,
              color: over ? _overColor : AppColors.primary,
              backgroundColor: AppColors.primarySoft,
            ),
          ),
        ],
      ),
    );
  }
}

class _WorkoutCard extends ConsumerWidget {
  const _WorkoutCard({required this.data});

  final Dashboard data;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final w = data.workout;
    final rate = w.completion.rate;
    final Widget child;
    if (data.missing(MissingData.workoutSchedule) &&
        w.today.isEmpty &&
        w.next == null) {
      child = _EmptyState(
        keyName: 'dashboard-empty-workout',
        message: 'Bạn chưa có lịch tập.',
        actionLabel: 'Lên lịch tập',
        onAction: () =>
            ref.read(homeTabProvider.notifier).select(HomeTab.training),
      );
    } else {
      child = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (w.today.isEmpty)
            const Text(
              'Hôm nay không có buổi tập.',
              key: Key('workout-today-empty'),
            )
          else
            for (final item in w.today)
              Padding(
                padding: const EdgeInsets.only(bottom: 6),
                child: Text(
                  [
                    item.title,
                    if (item.startTime != null) item.startTime!,
                  ].join(' · '),
                  key: const Key('workout-today-item'),
                  style: const TextStyle(fontWeight: FontWeight.w700),
                ),
              ),
          if (w.next != null) ...[
            const SizedBox(height: 4),
            Text(
              'Buổi tiếp theo: ${w.next!.title}'
              '${w.next!.date == null ? '' : ' · ${viDayMonth(w.next!.date!)}'}',
              key: const Key('workout-next'),
            ),
          ],
          const SizedBox(height: 12),
          Row(
            children: [
              const Expanded(child: Text('Tỷ lệ hoàn thành')),
              Text(
                rate == null ? '—' : '${(rate * 100).round()}%',
                key: const Key('completion-rate'),
                style: const TextStyle(
                  fontWeight: FontWeight.w800,
                  fontSize: 16,
                ),
              ),
            ],
          ),
        ],
      );
    }
    return _Card(
      cardKey: 'dashboard-workout',
      icon: Icons.fitness_center_rounded,
      title: 'Tập luyện',
      child: child,
    );
  }
}

class _BodyCard extends ConsumerWidget {
  const _BodyCard({required this.data});

  final Dashboard data;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final b = data.body;
    final Widget child;
    if (data.missing(MissingData.healthProfile) || b.currentWeightKg == null) {
      child = _EmptyState(
        keyName: 'dashboard-empty-body',
        message: 'Chưa có số đo cơ thể.',
        actionLabel: 'Hoàn thành hồ sơ',
        onAction: () => _openOnboarding(context, ref),
      );
    } else {
      final trend = switch (b.trend) {
        'UP' => Icons.arrow_upward_rounded,
        'DOWN' => Icons.arrow_downward_rounded,
        'FLAT' => Icons.arrow_forward_rounded,
        _ => null,
      };
      child = Row(
        children: [
          _Number(
            label: 'Cân nặng',
            value: '${formatVi(b.currentWeightKg!)} kg',
            keyName: 'body-weight',
          ),
          _Number(
            label: 'BMI',
            value: b.bmi == null ? '—' : formatVi(b.bmi!, decimals: 2),
            keyName: 'body-bmi',
          ),
          if (trend != null) Icon(trend, key: const Key('body-trend')),
        ],
      );
    }
    return _Card(
      cardKey: 'dashboard-body',
      icon: Icons.monitor_weight_outlined,
      title: 'Cơ thể',
      child: child,
    );
  }
}
