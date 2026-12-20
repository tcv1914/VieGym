import '../../../core/ui/catalog_media.dart';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/progress/presentation/progress_section.dart';
import '../application/exercise_list_controller.dart';
import '../data/exercise_models.dart';
import 'exercise_info.dart';
import 'exercise_widgets.dart';

/// Tải theo ID mỗi lần mở; bài bị ẩn sau khi danh sách đã tải → backend trả 404, hiện thông báo.
class ExerciseDetailPage extends ConsumerWidget {
  const ExerciseDetailPage({super.key, required this.id, required this.title});

  final String id;

  /// Tên từ thẻ danh sách, hiện trên AppBar trong lúc tải.
  final String title;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final detail = ref.watch(exerciseDetailProvider(id));
    return GymScaffold(
      appBar: GymAppBar(eyebrow: 'CHI TIẾT ĐỘNG TÁC', title: title),
      body: detail.when(
        skipLoadingOnRefresh: !detail.hasError,
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (error, _) => GymStateView(
          icon: Icons.error_outline_rounded,
          accent: AppColors.error,
          message: friendlyError(error),
          action: FilledButton.icon(
            onPressed: () => ref.invalidate(exerciseDetailProvider(id)),
            icon: const Icon(Icons.refresh_rounded, size: 18),
            label: const Text('Thử lại'),
          ),
        ),
        data: (d) => _Content(detail: d),
      ),
    );
  }
}

class _Content extends StatelessWidget {
  const _Content({required this.detail});

  final ExerciseDetail detail;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final s = detail.summary;
    const gap = SizedBox(height: 14);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.screenH,
        AppSpacing.lg,
        AppSpacing.screenH,
        AppSpacing.x3,
      ),
      children: [
        ExerciseOverviewCard(
          detail: detail,
          trailing: ExerciseFavoriteButton(
            exerciseId: s.id,
            favorite: s.favorite,
          ),
        ),
        if (detail.summary.thumbnailUrl?.isNotEmpty == true &&
            !detail.media.any((asset) => !asset.video))
          CatalogViewer(CatalogAsset(detail.summary.thumbnailUrl!, false)),
        if (detail.youtubeUrl case final link?) ...[
          gap,
          OutlinedButton.icon(
            key: const Key('exercise-youtube'),
            icon: const Icon(Icons.play_circle_fill, color: Color(0xFFC62828)),
            label: const Text('Xem hướng dẫn trên YouTube'),
            onPressed: () async {
              try {
                if (await launchUrl(
                  Uri.parse(link),
                  mode: LaunchMode.externalApplication,
                )) {
                  return;
                }
              } on Exception {
                // The device may not have a browser or YouTube installed.
              }
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(
                    content: Text('Không mở được liên kết YouTube.'),
                  ),
                );
              }
            },
          ),
        ],
        for (final asset in detail.media) CatalogViewer(asset),
        if (detail.description != null) ...[
          gap,
          ExerciseDescriptionCard(text: detail.description!),
        ],
        gap,
        ExerciseStepsCard(steps: detail.steps),
        if (detail.commonMistakes.isNotEmpty) ...[
          gap,
          ExerciseMistakesCard(mistakes: detail.commonMistakes),
        ],
        if (detail.safetyNotes.isNotEmpty) ...[
          gap,
          ExerciseSafetyCard(notes: detail.safetyNotes),
        ],
        gap,
        ExerciseEquipmentCard(equipment: s.equipment),
        gap,
        ProgressSection(exerciseId: s.id),
        gap,
        _Alternatives(exerciseId: s.id),
        gap,
        Container(
          padding: const EdgeInsets.all(14),
          decoration: BoxDecoration(
            color: AppColors.surfaceNested,
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: AppColors.borderSubtle),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (detail.contentSource != null) ...[
                Text(
                  'Nguồn nội dung: ${detail.contentSource}',
                  style: textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
                const SizedBox(height: 6),
              ],
              Text(
                'Hướng dẫn mang tính tham khảo, không thay thế chỉ dẫn của huấn luyện viên.',
                style: textTheme.bodySmall?.copyWith(
                  color: AppColors.textSecondary,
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

/// "Bài thay thế" từ `/exercises/{id}/alternatives`.
class _Alternatives extends ConsumerWidget {
  const _Alternatives({required this.exerciseId});

  final String exerciseId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final alternatives = ref.watch(exerciseAlternativesProvider(exerciseId));
    final textTheme = Theme.of(context).textTheme;
    final muted = textTheme.bodyMedium?.copyWith(
      color: AppColors.textSecondary,
    );
    return Column(
      key: const Key('exercise-alternatives'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const Padding(
          padding: EdgeInsets.only(bottom: AppSpacing.sm),
          child: GymSectionHeader(
            icon: Icons.swap_horiz_rounded,
            title: 'Bài thay thế',
          ),
        ),
        ...alternatives.when(
          skipLoadingOnRefresh: !alternatives.hasError,
          loading: () => const [
            Padding(
              padding: EdgeInsets.all(AppSpacing.lg),
              child: Center(child: CircularProgressIndicator()),
            ),
          ],
          error: (e, _) => [
            Row(
              children: [
                Expanded(
                  child: Text('Không tải được bài thay thế.', style: muted),
                ),
                TextButton(
                  onPressed: () =>
                      ref.invalidate(exerciseAlternativesProvider(exerciseId)),
                  child: const Text('Thử lại'),
                ),
              ],
            ),
          ],
          data: (items) => items.isEmpty
              ? [Text('Chưa có bài thay thế phù hợp.', style: muted)]
              : [
                  for (final e in items)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: ExerciseCard(
                        key: Key('alternative-${e.id}'),
                        exercise: e,
                        onTap: () => Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) =>
                                ExerciseDetailPage(id: e.id, title: e.name),
                          ),
                        ),
                      ),
                    ),
                ],
        ),
      ],
    );
  }
}
