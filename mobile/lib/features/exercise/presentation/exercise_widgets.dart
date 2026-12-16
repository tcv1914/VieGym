import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_radius.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/favorite_button.dart';
import '../../../core/ui/gym_ui.dart';
import '../application/exercise_list_controller.dart';
import '../data/catalog_models.dart';
import '../data/exercise_models.dart';
import 'exercise_media.dart';
import 'muscle_body_map.dart';

/// Trái tim yêu thích của một bài; trạng thái dùng chung mọi màn trong phiên.
class ExerciseFavoriteButton extends ConsumerWidget {
  const ExerciseFavoriteButton({
    super.key,
    required this.exerciseId,
    required this.favorite,
    this.compact = false,
  });

  final String exerciseId;

  /// Giá trị từ API; bị ghi đè nếu người dùng vừa đổi trong phiên.
  final bool favorite;
  final bool compact;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final overrides = ref.watch(exerciseFavoritesProvider);
    final current = overrides[exerciseId] ?? favorite;
    return FavoriteButton(
      key: Key('exercise-fav-$exerciseId'),
      favorite: current,
      compact: compact,
      onToggle: () => ref
          .read(exerciseFavoritesProvider.notifier)
          .toggle(exerciseId, current),
    );
  }
}

/// Chip thiết bị trung tính (không phải accent).
class EquipmentChip extends StatelessWidget {
  const EquipmentChip({super.key, required this.label, this.optional = false});

  final String label;
  final bool optional;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: AppColors.surfaceNested,
        borderRadius: BorderRadius.circular(AppRadius.pill),
        border: Border.all(color: AppColors.borderDefault),
      ),
      child: Text(
        optional ? '$label (tùy chọn)' : label,
        style: Theme.of(context).textTheme.labelSmall
            ?.copyWith(color: AppColors.textSecondary),
      ),
    );
  }
}

/// Nhãn độ khó: chấm màu + chữ (màu không là tín hiệu duy nhất).
class DifficultyTag extends StatelessWidget {
  const DifficultyTag({super.key, required this.code});

  final String code;

  @override
  Widget build(BuildContext context) {
    if (code.isEmpty) return const SizedBox.shrink();
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 7,
          height: 7,
          decoration: BoxDecoration(
            color: GymColors.difficultyColor(code),
            shape: BoxShape.circle,
          ),
        ),
        const SizedBox(width: 5),
        Text(
          difficultyLabel(code),
          style: Theme.of(context).textTheme.labelMedium
              ?.copyWith(color: AppColors.textSecondary),
        ),
      ],
    );
  }
}

/// Thẻ bài tập trong thư viện / yêu thích / bài thay thế: tên EN nổi bật, tên VI phụ,
/// cơ chính, thiết bị bắt buộc, độ khó và trái tim.
class ExerciseCard extends StatelessWidget {
  const ExerciseCard({
    super.key,
    required this.exercise,
    required this.onTap,
    this.showFavorite = true,
  });

  final ExerciseSummary exercise;
  final VoidCallback onTap;
  final bool showFavorite;

  @override
  Widget build(BuildContext context) {
    final e = exercise;
    final textTheme = Theme.of(context).textTheme;
    final muscles = e.primaryMuscleGroups.map((m) => m.name).join(' · ');
    final equipment = e.requiredEquipment;
    return GymCard(
      cardKey: Key('exercise-${e.id}'),
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.lg,
        AppSpacing.md,
        AppSpacing.xs,
        AppSpacing.md,
      ),
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (e.thumbnailUrl?.isNotEmpty == true) ...[
            ExerciseThumbnail(url: e.thumbnailUrl, size: 56),
            const SizedBox(width: AppSpacing.md),
          ] else if (e.primaryMuscleGroups.isNotEmpty) ...[
            SizedBox.square(
              dimension: 56,
              child: FittedBox(
                child: SizedBox(
                  width: 300,
                  child: MuscleBodyMap.fromMuscles(e.primaryMuscleGroups),
                ),
              ),
            ),
            const SizedBox(width: AppSpacing.md),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  e.name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                    height: 1.25,
                  ),
                ),
                if (e.nameVi != null && e.nameVi!.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Text(
                      e.nameVi!,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: textTheme.bodyMedium?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                  ),
                const SizedBox(height: AppSpacing.sm),
                Row(
                  children: [
                    DifficultyTag(code: e.difficulty),
                    if (muscles.isNotEmpty) ...[
                      const SizedBox(width: AppSpacing.sm),
                      const Icon(
                        Icons.accessibility_new_rounded,
                        size: 14,
                        color: AppColors.textTertiary,
                      ),
                      const SizedBox(width: 3),
                      Expanded(
                        child: Text(
                          muscles,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: textTheme.labelMedium?.copyWith(
                            color: AppColors.textSecondary,
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
                if (equipment.isNotEmpty) ...[
                  const SizedBox(height: AppSpacing.sm),
                  Wrap(
                    spacing: 6,
                    runSpacing: 6,
                    children: [
                      for (final q in equipment) EquipmentChip(label: q.name),
                    ],
                  ),
                ],
              ],
            ),
          ),
          if (showFavorite)
            ExerciseFavoriteButton(
              exerciseId: e.id,
              favorite: e.favorite,
              compact: true,
            ),
        ],
      ),
    );
  }
}
