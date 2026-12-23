import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../workout_widgets.dart';
import '../application/log_providers.dart';
import '../data/log_models.dart';
import 'log_format.dart';

/// Kết quả buổi tập đã lưu, chỉ đọc (docs/53 D10: không sửa/xóa tay).
class LogDetailPage extends ConsumerWidget {
  const LogDetailPage({super.key, required this.id});

  final String id;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final log = ref.watch(logDetailProvider(id));
    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'TỔNG KẾT BUỔI TẬP',
        title: 'Kết quả buổi tập',
      ),
      body: log.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(logDetailProvider(id)),
        ),
        data: (d) => LogDetailView(log: d),
      ),
    );
  }
}

/// Nội dung tổng kết (MH17/18): volume, thời lượng, kcal ước tính, huy hiệu PR, từng bài.
/// Dùng cho cả màn tổng kết ngay sau khi kết thúc và màn xem lại lịch sử.
class LogDetailView extends StatelessWidget {
  const LogDetailView({super.key, required this.log, this.footer});

  final LogDetail log;
  final Widget? footer;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final badges = log.badgeRecords;
    final kcal = log.estimatedCaloriesKcal;

    return ListView(
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
      children: [
        GymCard(
          padding: const EdgeInsets.all(18),
          borderColor: GymColors.vibrantGreen.withValues(alpha: 0.4),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                log.title,
                key: const Key('log-title'),
                style: theme.textTheme.titleLarge?.copyWith(
                  fontWeight: FontWeight.w800,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                '${viWeekday(log.completedAt)}, ${viDate(log.completedAt)} · '
                '${hhmm(log.completedAt.hour, log.completedAt.minute)}',
                style: TextStyle(color: scheme.onSurfaceVariant),
              ),
              const SizedBox(height: 14),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  GymPill(
                    label:
                        'Khối lượng: ${formatVi(log.totalVolumeKg, decimals: 0)} kg',
                    color: GymColors.flameOrange,
                  ),
                  GymPill(
                    label: 'Thời lượng: ${durationText(log.durationSeconds)}',
                    color: GymColors.bodyBlue,
                  ),
                  GymPill(
                    label: 'Hiệp: ${log.completedSets}/${log.plannedSets}',
                    color: GymColors.vibrantGreen,
                  ),
                  GymPill(
                    label: kcal == null
                        ? 'Kcal ước tính: —'
                        : 'Kcal ước tính: ~${formatVi(kcal, decimals: 0)}',
                    color: GymColors.tealAccent,
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Text(
                'Khối lượng = Σ số lần × kg của các hiệp đã hoàn thành. Kcal chỉ là ước tính theo cân nặng và thời lượng.',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: scheme.onSurfaceVariant,
                ),
              ),
              if (log.note != null) ...[
                const SizedBox(height: 10),
                Text('Ghi chú: ${log.note}'),
              ],
            ],
          ),
        ),
        if (badges.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: 12),
            child: GymCard(
              cardKey: const Key('log-pr-card'),
              padding: const EdgeInsets.all(14),
              borderColor: GymColors.accentLime,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Row(
                    children: [
                      Icon(Icons.emoji_events_rounded,
                          color: GymColors.flameOrange),
                      SizedBox(width: 8),
                      Text(
                        'Kỷ lục mới',
                        style: TextStyle(fontWeight: FontWeight.w800),
                      ),
                    ],
                  ),
                  for (final r in badges)
                    Padding(
                      padding: const EdgeInsets.only(top: 6),
                      child: Text(
                        '${r.exerciseName} · ${r.type.label}: '
                        '${kgText(r.value)} ${r.type.unit} '
                        '(trước đó ${kgText(r.previousValue!)})',
                        key: Key('pr-${r.exerciseId}-${r.type.code}'),
                      ),
                    ),
                ],
              ),
            ),
          ),
        for (final e in log.exercises)
          Padding(
            padding: const EdgeInsets.only(top: 12),
            child: GymCard(
              cardKey: Key('log-detail-ex-${e.sortOrder}'),
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      ExerciseThumbnail(url: e.thumbnailUrl, size: 48),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          '${e.sortOrder}. ${e.name}',
                          style: theme.textTheme.titleMedium?.copyWith(
                            fontWeight: FontWeight.w800,
                          ),
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  for (final s in e.sets)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 3),
                      child: Row(
                        children: [
                          Icon(
                            s.completed
                                ? Icons.check_circle_rounded
                                : Icons.radio_button_unchecked_rounded,
                            size: 18,
                            color: s.completed
                                ? GymColors.vibrantGreen
                                : scheme.outline,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text('Hiệp ${s.setNumber}: ${_setText(s)}'),
                          ),
                        ],
                      ),
                    ),
                ],
              ),
            ),
          ),
        ?footer,
      ],
    );
  }

  static String _setText(LogSet s) {
    final work = s.durationSeconds != null
        ? '${s.durationSeconds} giây'
        : '${s.reps ?? 0} lần';
    final w = s.weightKg;
    return [
      work,
      if (w != null && w > 0) '${kgText(w)} kg',
      if (s.rpe != null) 'RPE ${kgText(s.rpe!)}',
    ].join(' · ');
  }
}
