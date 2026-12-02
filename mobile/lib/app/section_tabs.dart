import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/ui/gym_ui.dart';
import 'home_tab.dart';

/// Thanh mục con của tab Tập luyện, gắn vào GymAppBar của từng màn gốc.
class TrainingSectionTabs extends ConsumerWidget implements PreferredSizeWidget {
  const TrainingSectionTabs({super.key});

  @override
  Size get preferredSize => const Size.fromHeight(GymSegmentBar.height);

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final current = ref.watch(trainingTabProvider);
    return GymSegmentBar(
      segments: const [
        GymSegment(
          key: Key('section-schedule'),
          label: 'Lịch tập',
          icon: Icons.calendar_month_rounded,
        ),
        GymSegment(
          key: Key('section-programs'),
          label: 'Giáo án',
          icon: Icons.event_note_rounded,
        ),
        GymSegment(
          key: Key('section-exercises'),
          label: 'Bài tập',
          icon: Icons.fitness_center_rounded,
        ),
      ],
      selected: current.index,
      onSelected: (i) =>
          ref.read(trainingTabProvider.notifier).select(TrainingTab.values[i]),
    );
  }
}

/// Thanh mục con của tab Dinh dưỡng.
class NutritionSectionTabs extends ConsumerWidget
    implements PreferredSizeWidget {
  const NutritionSectionTabs({super.key});

  @override
  Size get preferredSize => const Size.fromHeight(GymSegmentBar.height);

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final current = ref.watch(nutritionTabProvider);
    return GymSegmentBar(
      segments: const [
        GymSegment(
          key: Key('section-meal-plan'),
          label: 'Thực đơn',
          icon: Icons.dinner_dining_rounded,
        ),
        GymSegment(
          key: Key('section-foods'),
          label: 'Món ăn',
          icon: Icons.restaurant_menu_rounded,
        ),
      ],
      selected: current.index,
      onSelected: (i) => ref
          .read(nutritionTabProvider.notifier)
          .select(NutritionTab.values[i]),
    );
  }
}
