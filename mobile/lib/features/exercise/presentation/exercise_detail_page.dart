import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/ui/gym_ui.dart';
import '../../workout/progress/presentation/progress_section.dart';
import '../application/exercise_list_controller.dart';
import '../data/exercise_models.dart';
import 'exercise_info.dart';

/// Tải theo ID mỗi lần mở; bài bị ẩn sau khi danh sách đã tải → backend trả 404, hiện thông báo.
class ExerciseDetailPage extends ConsumerWidget {
  const ExerciseDetailPage({super.key, required this.id, required this.title});

  final String id;

  /// Tên từ thẻ danh sách, hiện trên AppBar trong lúc tải.
  final String title;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final detail = ref.watch(exerciseDetailProvider(id));
    final filters = ref.watch(exerciseFiltersProvider).value;
    return GymScaffold(
      appBar: GymAppBar(eyebrow: 'CHI TIẾT ĐỘNG TÁC', title: title),
      body: detail.when(
        skipLoadingOnRefresh: !detail.hasError,
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (error, _) => GymStateView(
          icon: Icons.error_outline_rounded,
          accent: Theme.of(context).colorScheme.error,
          message: error.toString(),
          action: FilledButton.icon(
            onPressed: () => ref.invalidate(exerciseDetailProvider(id)),
            icon: const Icon(Icons.refresh_rounded, size: 18),
            label: const Text('Thử lại'),
          ),
        ),
        data: (d) => _Content(detail: d, filters: filters),
      ),
    );
  }
}

class _Content extends StatelessWidget {
  const _Content({required this.detail, required this.filters});

  final ExerciseDetail detail;
  final ExerciseFilters? filters;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final s = detail.summary;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
      children: [
        ExerciseOverviewCard(detail: detail, filters: filters),
        const SizedBox(height: 14),
        ExerciseStepsCard(steps: detail.steps),
        if (detail.commonMistakes.isNotEmpty) ...[
          const SizedBox(height: 14),
          ExerciseMistakesCard(mistakes: detail.commonMistakes),
        ],
        const SizedBox(height: 14),
        ProgressSection(exerciseId: s.id),
        const SizedBox(height: 14),
        Container(
          padding: const EdgeInsets.all(14),
          decoration: BoxDecoration(
            color: scheme.surfaceContainerLowest,
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: scheme.outlineVariant.withValues(alpha: 0.5),
            ),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (detail.contentSource != null) ...[
                Text(
                  'Nguồn nội dung: ${detail.contentSource}',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: scheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: 6),
              ],
              Text(
                'Hướng dẫn mang tính tham khảo, không thay thế chỉ dẫn của huấn luyện viên.',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: scheme.onSurfaceVariant,
                  fontStyle: FontStyle.italic,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
