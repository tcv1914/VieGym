import 'package:flutter/material.dart';

import '../../../core/ui/gym_ui.dart';
import '../data/exercise_models.dart';
import 'exercise_media.dart';

/// Phần hiển thị động tác dùng chung cho trang chi tiết động tác và màn thực hiện bài
/// (docs/47 B4): tên, nhóm cơ / dụng cụ / độ khó, ảnh/GIF.
class ExerciseOverviewCard extends StatelessWidget {
  const ExerciseOverviewCard({
    super.key,
    required this.detail,
    required this.filters,
  });

  final ExerciseDetail detail;
  final ExerciseFilters? filters;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final s = detail.summary;
    final diffColor = GymColors.difficultyColor(s.difficulty);
    return GymCard(
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            s.name,
            style: theme.textTheme.titleLarge?.copyWith(
              fontWeight: FontWeight.w800,
              height: 1.25,
            ),
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              GymPill(
                icon: Icons.accessibility_new_rounded,
                label:
                    filters?.muscleGroupLabel(s.muscleGroup) ?? s.muscleGroup,
                color: GymColors.tealAccent,
              ),
              GymPill(
                icon: Icons.fitness_center_rounded,
                label: filters?.equipmentLabel(s.equipment) ?? s.equipment,
                color: GymColors.bodyBlue,
              ),
              GymPill(
                icon: Icons.speed_rounded,
                label: filters?.difficultyLabel(s.difficulty) ?? s.difficulty,
                color: diffColor,
              ),
            ],
          ),
          const SizedBox(height: 16),
          // Ngày 6 chỉ hiển thị ảnh/GIF; VIDEO (chưa có dữ liệu) coi như chưa có media.
          ExerciseMedia(
            url: detail.hasImageMedia ? detail.mediaUrl : null,
            license: detail.hasImageMedia ? detail.mediaLicense : null,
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
    return GymCard(
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.format_list_numbered_rounded,
            title: 'Các bước thực hiện',
          ),
          const SizedBox(height: 14),
          for (final (i, step) in steps.indexed)
            Padding(
              padding: EdgeInsets.only(bottom: i == steps.length - 1 ? 0 : 12),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    width: 26,
                    height: 26,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: GymColors.vibrantGreen.withValues(alpha: 0.14),
                      shape: BoxShape.circle,
                    ),
                    child: Text(
                      '${i + 1}',
                      style: const TextStyle(
                        color: GymColors.heroMid,
                        fontSize: 12.5,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Padding(
                      padding: const EdgeInsets.only(top: 3),
                      child: Text(
                        step,
                        style: const TextStyle(fontSize: 14.5, height: 1.4),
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

/// "Lỗi thường gặp"; gọi khi danh sách không rỗng.
class ExerciseMistakesCard extends StatelessWidget {
  const ExerciseMistakesCard({super.key, required this.mistakes});

  final List<String> mistakes;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return GymCard(
      padding: const EdgeInsets.all(18),
      borderColor: scheme.error.withValues(alpha: 0.28),
      color: scheme.errorContainer.withValues(alpha: 0.22),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          GymSectionHeader(
            icon: Icons.warning_amber_rounded,
            title: 'Lỗi thường gặp',
            accent: scheme.error,
          ),
          const SizedBox(height: 12),
          for (final (i, mistake) in mistakes.indexed)
            Padding(
              padding: EdgeInsets.only(
                bottom: i == mistakes.length - 1 ? 0 : 10,
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Icon(
                      Icons.close_rounded,
                      size: 18,
                      color: scheme.error,
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      mistake,
                      style: const TextStyle(fontSize: 14, height: 1.4),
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
