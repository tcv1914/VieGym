import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/gym_ui.dart';
import '../data/catalog_models.dart';
import '../data/exercise_models.dart';
import 'exercise_widgets.dart';
import 'muscle_body_map.dart';

/// Phần hiển thị động tác dùng chung cho trang chi tiết và màn thực hiện bài (docs/47 B4):
/// tên EN + VI, độ khó, kiểu chuyển động và minh họa nhóm cơ (thay media, docs/50 §1).
class ExerciseOverviewCard extends StatelessWidget {
  const ExerciseOverviewCard({super.key, required this.detail, this.trailing});

  final ExerciseDetail detail;

  /// Vd. nút yêu thích ở góc phải tiêu đề.
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final s = detail.summary;
    final pattern = s.movementPattern;
    final primary = detail.primaryMuscles;
    final secondary = detail.secondaryMuscles;
    final isCardio = detail.allMuscles.any((m) => m.code == 'CARDIO');
    return GymCard(
      padding: const EdgeInsets.all(AppSpacing.lg + 2),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      s.name,
                      key: const Key('exercise-name-en'),
                      style: textTheme.titleLarge?.copyWith(
                        fontWeight: FontWeight.w800,
                        height: 1.25,
                      ),
                    ),
                    if (s.nameVi != null && s.nameVi!.isNotEmpty) ...[
                      const SizedBox(height: 2),
                      Text(
                        s.nameVi!,
                        key: const Key('exercise-name-vi'),
                        style: textTheme.bodyLarge?.copyWith(
                          color: AppColors.textSecondary,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              ?trailing,
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              if (s.difficulty.isNotEmpty)
                GymPill(
                  icon: Icons.speed_rounded,
                  label: difficultyLabel(s.difficulty),
                  color: GymColors.difficultyColor(s.difficulty),
                ),
              if (pattern != null && pattern.isNotEmpty)
                GymPill(
                  icon: Icons.swap_calls_rounded,
                  label: movementPatternLabel(pattern),
                  color: AppColors.textSecondary,
                ),
            ],
          ),
          if (primary.isNotEmpty || secondary.isNotEmpty) ...[
            const SizedBox(height: AppSpacing.lg),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(AppSpacing.md),
              decoration: BoxDecoration(
                color: AppColors.surfaceNested,
                borderRadius: BorderRadius.circular(14),
              ),
              child: Center(
                child: MuscleBodyMap.fromMuscles(
                  detail.allMuscles,
                  key: const Key('exercise-body-map'),
                ),
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            MuscleLegend(primary: primary, secondary: secondary),
            if (isCardio) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(
                'Bài cardio tác động toàn thân.',
                style: textTheme.bodySmall?.copyWith(
                  color: AppColors.textTertiary,
                ),
              ),
            ],
          ],
        ],
      ),
    );
  }
}

/// Đoạn mô tả ngắn của bài.
class ExerciseDescriptionCard extends StatelessWidget {
  const ExerciseDescriptionCard({super.key, required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return GymCard(
      padding: const EdgeInsets.all(AppSpacing.lg + 2),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.description_outlined,
            title: 'Mô tả',
          ),
          const SizedBox(height: AppSpacing.md),
          Text(
            text,
            style: Theme.of(context).textTheme.bodyMedium
                ?.copyWith(height: 1.45),
          ),
        ],
      ),
    );
  }
}

/// "Các bước thực hiện", đánh số.
class ExerciseStepsCard extends StatelessWidget {
  const ExerciseStepsCard({super.key, required this.steps});

  final List<String> steps;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return GymCard(
      padding: const EdgeInsets.all(AppSpacing.lg + 2),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.format_list_numbered_rounded,
            title: 'Các bước thực hiện',
          ),
          const SizedBox(height: 14),
          if (steps.isEmpty)
            Text(
              'Chưa có hướng dẫn từng bước cho bài này.',
              style: textTheme.bodyMedium?.copyWith(
                color: AppColors.textTertiary,
              ),
            ),
          for (final (i, step) in steps.indexed)
            Padding(
              padding: EdgeInsets.only(
                bottom: i == steps.length - 1 ? 0 : AppSpacing.md,
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    width: 26,
                    height: 26,
                    alignment: Alignment.center,
                    decoration: const BoxDecoration(
                      color: AppColors.primarySoft,
                      shape: BoxShape.circle,
                    ),
                    child: Text(
                      '${i + 1}',
                      style: textTheme.labelMedium?.copyWith(
                        color: AppColors.primaryDark,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                  const SizedBox(width: AppSpacing.md),
                  Expanded(
                    child: Padding(
                      padding: const EdgeInsets.only(top: 3),
                      child: Text(
                        step,
                        style: textTheme.bodyMedium?.copyWith(
                          fontSize: 14.5,
                          height: 1.4,
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// Danh sách gạch đầu dòng có icon, dùng cho "Lỗi thường gặp" và "Lưu ý an toàn".
class _BulletCard extends StatelessWidget {
  const _BulletCard({
    super.key,
    required this.title,
    required this.icon,
    required this.bulletIcon,
    required this.items,
    required this.accent,
    this.background,
    this.border,
  });

  final String title;
  final IconData icon;
  final IconData bulletIcon;
  final List<String> items;
  final Color accent;
  final Color? background;
  final Color? border;

  @override
  Widget build(BuildContext context) {
    return GymCard(
      padding: const EdgeInsets.all(AppSpacing.lg + 2),
      color: background,
      borderColor: border,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          GymSectionHeader(icon: icon, title: title, accent: accent),
          const SizedBox(height: AppSpacing.md),
          for (final (i, item) in items.indexed)
            Padding(
              padding: EdgeInsets.only(bottom: i == items.length - 1 ? 0 : 10),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Icon(bulletIcon, size: 18, color: accent),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      item,
                      style: Theme.of(context).textTheme.bodyMedium
                          ?.copyWith(height: 1.4),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// "Lỗi thường gặp"; gọi khi danh sách không rỗng.
class ExerciseMistakesCard extends StatelessWidget {
  const ExerciseMistakesCard({super.key, required this.mistakes});

  final List<String> mistakes;

  @override
  Widget build(BuildContext context) => _BulletCard(
    title: 'Lỗi thường gặp',
    icon: Icons.report_gmailerrorred_rounded,
    bulletIcon: Icons.close_rounded,
    items: mistakes,
    accent: AppColors.error,
  );
}

/// "Lưu ý an toàn" theo kiểu cảnh báo (warning semantic).
class ExerciseSafetyCard extends StatelessWidget {
  const ExerciseSafetyCard({super.key, required this.notes});

  final List<String> notes;

  @override
  Widget build(BuildContext context) => _BulletCard(
    key: const Key('exercise-safety'),
    title: 'Lưu ý an toàn',
    icon: Icons.health_and_safety_outlined,
    bulletIcon: Icons.warning_amber_rounded,
    items: notes,
    accent: AppColors.warning,
    background: AppColors.warningSoft,
    border: AppColors.warningBorder,
  );
}

/// Thiết bị cần dùng; thiết bị không bắt buộc ghi "(tùy chọn)".
class ExerciseEquipmentCard extends StatelessWidget {
  const ExerciseEquipmentCard({super.key, required this.equipment});

  final List<ExerciseEquipment> equipment;

  @override
  Widget build(BuildContext context) {
    return GymCard(
      padding: const EdgeInsets.all(AppSpacing.lg + 2),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.fitness_center_rounded,
            title: 'Thiết bị',
          ),
          const SizedBox(height: AppSpacing.md),
          if (equipment.isEmpty)
            Text(
              'Không cần dụng cụ.',
              style: Theme.of(context).textTheme.bodyMedium
                  ?.copyWith(color: AppColors.textSecondary),
            )
          else
            Wrap(
              spacing: AppSpacing.sm,
              runSpacing: AppSpacing.sm,
              children: [
                for (final q in equipment)
                  EquipmentChip(label: q.name, optional: !q.required),
              ],
            ),
        ],
      ),
    );
  }
}
