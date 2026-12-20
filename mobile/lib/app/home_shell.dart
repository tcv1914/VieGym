import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/ui/gym_ui.dart';
import '../features/ai/presentation/conversation_list_page.dart';
import '../features/dashboard/application/dashboard_providers.dart';
import '../features/dashboard/presentation/dashboard_page.dart';
import '../features/exercise/presentation/equipment_selection_page.dart';
import '../features/exercise/presentation/exercise_list_page.dart';
import '../features/nutrition/food/presentation/food_list_page.dart';
import '../features/nutrition/meal/presentation/meal_plan_page.dart';
import '../features/profile/presentation/profile_page.dart';
import '../features/workout/program/presentation/program_list_page.dart';
import '../features/workout/session/presentation/active_session_banner.dart';
import '../features/workout/schedule/presentation/schedule_week_page.dart';
import 'home_tab.dart';
import 'section_tabs.dart';

/// Các tab sau đăng nhập (5 tab theo khuyến nghị Material 3 cho thanh điều hướng đáy).
/// IndexedStack giữ trạng thái từng tab/mục con (từ khóa, bộ lọc, vị trí cuộn) khi chuyển
/// qua lại. Mỗi màn chỉ được dựng ở lần mở đầu tiên, tránh gọi API khi chưa xem.
class HomeShell extends ConsumerWidget {
  const HomeShell({super.key});

  static const _destinations = <(IconData, IconData, String)>[
    (Icons.home_outlined, Icons.home_rounded, 'Tổng quan'),
    (Icons.fitness_center_outlined, Icons.fitness_center_rounded, 'Tập luyện'),
    (Icons.restaurant_outlined, Icons.restaurant_rounded, 'Dinh dưỡng'),
    (Icons.person_outline_rounded, Icons.person_rounded, 'Cá nhân'),
    (Icons.auto_awesome_outlined, Icons.auto_awesome_rounded, 'AI Coach'),
  ];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final current = ref.watch(homeTabProvider);
    // Back ở tab khác Tổng quan thì về Tổng quan; ở Tổng quan mới thoát app.
    return PopScope(
      canPop: current == HomeTab.dashboard,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        ref.invalidate(dashboardProvider);
        ref.read(homeTabProvider.notifier).select(HomeTab.dashboard);
      },
      child: Scaffold(
      body: _LazyStack(
        index: current.index,
        builders: [
          (_) => const DashboardPage(),
          (_) => const _TrainingSection(),
          (_) => const _NutritionSection(),
          (_) => const ProfilePage(),
          (_) => const ConversationListPage(),
        ],
      ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: current.index,
        indicatorColor: GymColors.vibrantGreen.withValues(alpha: 0.16),
        labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
        onDestinationSelected: (i) {
          final tab = HomeTab.values[i];
          // Quay lại Tổng quan luôn tải lại: lưới an toàn nếu một màn ghi nào đó quên báo.
          if (tab == HomeTab.dashboard && current != HomeTab.dashboard) {
            ref.invalidate(dashboardProvider);
          }
          ref.read(homeTabProvider.notifier).select(tab);
        },
        destinations: [
          for (final (icon, selectedIcon, label) in _destinations)
            NavigationDestination(
              icon: Icon(icon),
              selectedIcon: Icon(selectedIcon, color: GymColors.heroMid),
              label: label,
            ),
        ],
      ),
    ),
    );
  }
}

/// Lần đầu mở khu Tập luyện: nếu chưa chọn thiết bị thì mở màn chọn (bỏ qua được).
class _TrainingSection extends ConsumerStatefulWidget {
  const _TrainingSection();

  @override
  ConsumerState<_TrainingSection> createState() => _TrainingSectionState();
}

class _TrainingSectionState extends ConsumerState<_TrainingSection> {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      maybeShowEquipmentOnboarding(context, ref);
      // Còn buổi tập dở trên server (kể cả sau khi app bị tắt) thì vào lại màn tập.
      maybeResumeActiveSession(context, ref);
    });
  }

  @override
  Widget build(BuildContext context) {
    return _LazyStack(
      index: ref.watch(trainingTabProvider).index,
      builders: [
        (_) => const ScheduleWeekPage(sectionTabs: TrainingSectionTabs()),
        (_) => const ProgramListPage(sectionTabs: TrainingSectionTabs()),
        (_) => const ExerciseListPage(sectionTabs: TrainingSectionTabs()),
      ],
    );
  }
}

class _NutritionSection extends ConsumerWidget {
  const _NutritionSection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return _LazyStack(
      index: ref.watch(nutritionTabProvider).index,
      builders: [
        (_) => const MealPlanPage(sectionTabs: NutritionSectionTabs()),
        (_) => const FoodListPage(sectionTabs: NutritionSectionTabs()),
      ],
    );
  }
}

/// IndexedStack chỉ dựng con khi được mở lần đầu, sau đó giữ nguyên trạng thái.
class _LazyStack extends StatefulWidget {
  const _LazyStack({required this.index, required this.builders});

  final int index;
  final List<WidgetBuilder> builders;

  @override
  State<_LazyStack> createState() => _LazyStackState();
}

class _LazyStackState extends State<_LazyStack> {
  final _opened = <int>{};

  @override
  Widget build(BuildContext context) {
    _opened.add(widget.index);
    return IndexedStack(
      index: widget.index,
      children: [
        for (var i = 0; i < widget.builders.length; i++)
          _opened.contains(i)
              ? widget.builders[i](context)
              : const SizedBox.shrink(),
      ],
    );
  }
}
