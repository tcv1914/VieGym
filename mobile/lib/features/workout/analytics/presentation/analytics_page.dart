import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/network/error_text.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../log/presentation/log_format.dart';
import '../../progress/application/progress_providers.dart';
import '../../progress/data/progress_models.dart';
import '../../progress/presentation/records_page.dart';
import '../../workout_widgets.dart';
import '../application/analytics_providers.dart';
import '../data/analytics_models.dart';

/// Màu nhấn khu Phục hồi (docs/53 tiêu đề: cyan #2CC7B5).
const recoveryAccent = Color(0xFF2CC7B5);

/// MH28 "Tiến độ & Phân tích": bộ lọc kỳ, tổng tải, phân bổ Đẩy/Kéo/Chân, biểu đồ volume,
/// tỷ lệ hoàn thành, ma trận phục hồi nhóm cơ, danh sách PR.
class AnalyticsPage extends ConsumerWidget {
  const AnalyticsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final range = ref.watch(analyticsRangeProvider);
    final analytics = ref.watch(analyticsProvider(range));
    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'THEO DÕI',
        title: 'Tiến độ & Phân tích',
      ),
      body: RefreshIndicator(
        color: GymColors.vibrantGreen,
        onRefresh: () async {
          ref.invalidate(recoveryProvider);
          ref.invalidate(workoutRecordsProvider);
          await ref.refresh(analyticsProvider(range).future).catchError((_) {
            return Analytics.fromJson(const {});
          });
        },
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
          children: [
            _RangeFilter(selected: range),
            const SizedBox(height: 14),
            analytics.when(
              loading: () => const Padding(
                padding: EdgeInsets.symmetric(vertical: 48),
                child: Center(
                  key: Key('analytics-loading'),
                  child: CircularProgressIndicator(),
                ),
              ),
              error: (e, _) => SizedBox(
                key: const Key('analytics-error'),
                height: 260,
                child: ErrorRetry(
                  error: e,
                  onRetry: () => ref.invalidate(analyticsProvider(range)),
                ),
              ),
              data: (a) => _AnalyticsBody(analytics: a),
            ),
            const SizedBox(height: 14),
            const _RecoverySection(),
            const SizedBox(height: 14),
            const _RecordsSection(),
          ],
        ),
      ),
    );
  }
}

class _RangeFilter extends ConsumerWidget {
  const _RangeFilter({required this.selected});

  final AnalyticsRange selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return SegmentedButton<AnalyticsRange>(
      key: const Key('analytics-range'),
      showSelectedIcon: false,
      segments: [
        for (final r in AnalyticsRange.values)
          ButtonSegment(
            value: r,
            label: Text(r.label, key: Key('range-${r.code}')),
          ),
      ],
      selected: {selected},
      onSelectionChanged: (s) =>
          ref.read(analyticsRangeProvider.notifier).select(s.first),
    );
  }
}

String _kg(double v) => '${formatVi(v, decimals: 0)} kg';

/// "+12,5%", "-3,0%", null → "—".
String overloadText(double? pct) {
  if (pct == null) return '—';
  final sign = pct > 0 ? '+' : '';
  return '$sign${formatVi(pct, decimals: 1)}%';
}

class _AnalyticsBody extends StatelessWidget {
  const _AnalyticsBody({required this.analytics});

  final Analytics analytics;

  @override
  Widget build(BuildContext context) {
    final t = analytics.totals;
    final scheme = Theme.of(context).colorScheme;
    final pct = analytics.progressiveOverloadPct;
    final overloadColor = pct == null
        ? scheme.onSurfaceVariant
        : pct >= 0
        ? AppColors.success
        : AppColors.error;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GymCard(
          cardKey: const Key('analytics-volume-card'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Tổng tải', style: TextStyle(color: scheme.onSurfaceVariant)),
              const SizedBox(height: 4),
              Text(
                _kg(t.volumeKg),
                key: const Key('analytics-volume'),
                style: Theme.of(context).textTheme.headlineMedium?.copyWith(
                  fontWeight: FontWeight.w800,
                ),
              ),
              const SizedBox(height: 6),
              Row(
                children: [
                  Icon(
                    pct == null
                        ? Icons.remove_rounded
                        : pct >= 0
                        ? Icons.trending_up_rounded
                        : Icons.trending_down_rounded,
                    size: 18,
                    color: overloadColor,
                  ),
                  const SizedBox(width: 4),
                  Text(
                    overloadText(pct),
                    key: const Key('analytics-overload'),
                    style: TextStyle(
                      color: overloadColor,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      'so với kỳ trước (${_kg(analytics.previousVolumeKg)})',
                      style: TextStyle(
                        color: scheme.onSurfaceVariant,
                        fontSize: 12.5,
                      ),
                    ),
                  ),
                ],
              ),
              const Divider(height: 24),
              Row(
                children: [
                  _Stat(label: 'Buổi tập', value: '${t.workouts}'),
                  _Stat(label: 'Thời gian', value: durationText(t.durationMinutes * 60)),
                  _Stat(label: 'Hiệp', value: '${t.completedSets}'),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        _SplitCard(split: analytics.split),
        const SizedBox(height: 12),
        _SeriesCard(series: analytics.volumeSeries),
        const SizedBox(height: 12),
        _CompletionCard(completion: analytics.completion),
      ],
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => Expanded(
    child: Column(
      children: [
        FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            value,
            style: const TextStyle(fontWeight: FontWeight.w800),
          ),
        ),
        Text(
          label,
          textAlign: TextAlign.center,
          style: TextStyle(
            color: Theme.of(context).colorScheme.onSurfaceVariant,
            fontSize: 12,
          ),
        ),
      ],
    ),
  );
}

const _splitColors = {
  SplitGroup.push: AppColors.primary,
  SplitGroup.pull: AppColors.accentBlue,
  SplitGroup.legs: AppColors.accentAmber,
  SplitGroup.other: AppColors.textTertiary,
};

class _SplitCard extends StatelessWidget {
  const _SplitCard({required this.split});

  final Map<SplitGroup, SplitShare> split;

  @override
  Widget build(BuildContext context) {
    final total = split.values.fold<double>(0, (s, e) => s + e.volumeKg);
    return GymCard(
      cardKey: const Key('analytics-split'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.pie_chart_outline_rounded,
            title: 'Phân bổ Đẩy / Kéo / Chân',
          ),
          const SizedBox(height: 12),
          if (total <= 0)
            const Text(
              'Chưa có dữ liệu trong kỳ này.',
              key: Key('analytics-split-empty'),
            )
          else
            for (final g in SplitGroup.values)
              if ((split[g]?.volumeKg ?? 0) > 0 || g != SplitGroup.other)
                Padding(
                  padding: const EdgeInsets.only(bottom: 10),
                  child: _SplitBar(
                    group: g,
                    share: split[g] ?? const SplitShare(volumeKg: 0, pct: 0),
                  ),
                ),
        ],
      ),
    );
  }
}

class _SplitBar extends StatelessWidget {
  const _SplitBar({required this.group, required this.share});

  final SplitGroup group;
  final SplitShare share;

  @override
  Widget build(BuildContext context) {
    final color = _splitColors[group]!;
    return Column(
      key: Key('split-${group.code}'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Flexible(
              child: Text(
                group.label,
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
            const SizedBox(width: 8),
            Text(
              '${formatVi(share.pct, decimals: 0)}% · ${_kg(share.volumeKg)}',
              style: TextStyle(
                color: Theme.of(context).colorScheme.onSurfaceVariant,
                fontSize: 12.5,
              ),
            ),
          ],
        ),
        const SizedBox(height: 4),
        ClipRRect(
          borderRadius: BorderRadius.circular(6),
          child: LinearProgressIndicator(
            value: (share.pct / 100).clamp(0.0, 1.0),
            minHeight: 10,
            color: color,
            backgroundColor: color.withValues(alpha: 0.14),
          ),
        ),
      ],
    );
  }
}

class _SeriesCard extends StatelessWidget {
  const _SeriesCard({required this.series});

  final List<VolumePoint> series;

  @override
  Widget build(BuildContext context) {
    final maxV = series.fold<double>(0, (m, p) => p.volumeKg > m ? p.volumeKg : m);
    return GymCard(
      cardKey: const Key('analytics-series'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.bar_chart_rounded,
            title: 'Khối lượng theo thời gian',
          ),
          const SizedBox(height: 12),
          if (series.isEmpty || maxV <= 0)
            const Text(
              'Chưa có buổi tập nào trong kỳ này.',
              key: Key('analytics-series-empty'),
            )
          else
            SizedBox(
              height: 150,
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  for (final p in series)
                    Expanded(
                      child: Tooltip(
                        message: '${viDayMonth(p.date)}: ${_kg(p.volumeKg)}',
                        child: Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 1.5),
                          child: Container(
                            key: Key('series-${isoDate(p.date)}'),
                            height: 4 + 140 * (p.volumeKg / maxV),
                            decoration: BoxDecoration(
                              color: AppColors.primary,
                              borderRadius: BorderRadius.circular(3),
                            ),
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            ),
          if (series.length > 1) ...[
            const SizedBox(height: 6),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(viDayMonth(series.first.date), style: _axis(context)),
                Text(viDayMonth(series.last.date), style: _axis(context)),
              ],
            ),
          ],
        ],
      ),
    );
  }

  TextStyle _axis(BuildContext context) => TextStyle(
    fontSize: 11.5,
    color: Theme.of(context).colorScheme.onSurfaceVariant,
  );
}

class _CompletionCard extends StatelessWidget {
  const _CompletionCard({required this.completion});

  final AnalyticsCompletion completion;

  @override
  Widget build(BuildContext context) {
    final c = completion;
    return GymCard(
      cardKey: const Key('analytics-completion'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.task_alt_rounded,
            title: 'Tỷ lệ hoàn thành lịch tập',
          ),
          const SizedBox(height: 10),
          if (c.eligible == 0)
            const Text(
              'Chưa có buổi nào đến hạn trong kỳ này.',
              key: Key('analytics-completion-empty'),
            )
          else ...[
            Text(
              '${formatVi(c.percent, decimals: 0)}%  (${c.completed}/${c.eligible} buổi)',
              key: const Key('analytics-completion-text'),
              style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18),
            ),
            const SizedBox(height: 8),
            ClipRRect(
              borderRadius: BorderRadius.circular(6),
              child: LinearProgressIndicator(
                value: (c.percent / 100).clamp(0.0, 1.0),
                minHeight: 10,
                color: AppColors.primary,
                backgroundColor: AppColors.primarySoft,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

Color recoveryColor(RecoveryStatus s) => switch (s) {
  RecoveryStatus.ready => recoveryAccent,
  RecoveryStatus.partial => const Color(0xFF9DE3DA),
  RecoveryStatus.recovering => const Color(0xFFD5DDD9),
};

class _RecoverySection extends ConsumerWidget {
  const _RecoverySection();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final recovery = ref.watch(recoveryProvider);
    return GymCard(
      cardKey: const Key('analytics-recovery'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.self_improvement_rounded,
            title: 'Phục hồi nhóm cơ',
            accent: recoveryAccent,
          ),
          const SizedBox(height: 12),
          recovery.when(
            loading: () => const Center(child: CircularProgressIndicator()),
            error: (e, _) => Column(
              key: const Key('recovery-error'),
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(friendlyError(e)),
                TextButton.icon(
                  onPressed: () => ref.invalidate(recoveryProvider),
                  icon: const Icon(Icons.refresh_rounded, size: 18),
                  label: const Text('Thử lại'),
                ),
              ],
            ),
            data: (list) => list.isEmpty
                ? const Text(
                    'Chưa có dữ liệu phục hồi.',
                    key: Key('recovery-empty'),
                  )
                : Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [for (final m in list) _RecoveryTile(muscle: m)],
                  ),
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 12,
            children: [
              for (final s in RecoveryStatus.values.reversed)
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Container(
                      width: 10,
                      height: 10,
                      decoration: BoxDecoration(
                        color: recoveryColor(s),
                        shape: BoxShape.circle,
                      ),
                    ),
                    const SizedBox(width: 4),
                    Text(s.label, style: const TextStyle(fontSize: 11.5)),
                  ],
                ),
            ],
          ),
        ],
      ),
    );
  }
}

class _RecoveryTile extends StatelessWidget {
  const _RecoveryTile({required this.muscle});

  final MuscleRecovery muscle;

  @override
  Widget build(BuildContext context) {
    final m = muscle;
    final last = m.lastTrainedAt;
    return Semantics(
      label: '${m.name}: ${m.status.label}',
      child: Container(
        key: Key('recovery-${m.muscleGroupId}'),
        width: 104,
        padding: const EdgeInsets.all(10),
        decoration: BoxDecoration(
          color: recoveryColor(m.status),
          borderRadius: BorderRadius.circular(12),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              m.name,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                fontWeight: FontWeight.w800,
                color: AppColors.textPrimary,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              m.status.label,
              key: Key('recovery-status-${m.muscleGroupId}'),
              style: const TextStyle(fontSize: 12, color: AppColors.textPrimary),
            ),
            Text(
              last == null
                  ? 'Chưa tập'
                  : '${formatVi(m.recoveryPct, decimals: 0)}% · ${viDayMonth(last)}',
              style: const TextStyle(fontSize: 11.5, color: AppColors.textSecondary),
            ),
          ],
        ),
      ),
    );
  }
}

class _RecordsSection extends ConsumerWidget {
  const _RecordsSection();

  static const _preview = 5;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final records = ref.watch(workoutRecordsProvider);
    return GymCard(
      cardKey: const Key('analytics-records'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          GymSectionHeader(
            icon: Icons.emoji_events_rounded,
            title: 'Kỷ lục cá nhân',
            accent: AppColors.accentAmber,
            trailing: TextButton(
              key: const Key('analytics-records-all'),
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute(builder: (_) => const RecordsPage()),
              ),
              child: const Text('Xem tất cả'),
            ),
          ),
          const SizedBox(height: 8),
          records.when(
            loading: () => const Center(child: CircularProgressIndicator()),
            error: (e, _) => Column(
              key: const Key('records-error'),
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(friendlyError(e)),
                TextButton.icon(
                  onPressed: () => ref.invalidate(workoutRecordsProvider),
                  icon: const Icon(Icons.refresh_rounded, size: 18),
                  label: const Text('Thử lại'),
                ),
              ],
            ),
            data: (list) {
              if (list.isEmpty) {
                return const Text(
                  'Chưa có kỷ lục nào. Hoàn thành một buổi tập để lập kỷ lục đầu tiên.',
                  key: Key('analytics-records-empty'),
                );
              }
              final sorted = [...list]
                ..sort((a, b) => b.achievedOn.compareTo(a.achievedOn));
              return Column(
                children: [
                  for (final r in sorted.take(_preview)) _PrRow(record: r),
                ],
              );
            },
          ),
        ],
      ),
    );
  }
}

class _PrRow extends StatelessWidget {
  const _PrRow({required this.record});

  final WorkoutRecord record;

  @override
  Widget build(BuildContext context) {
    final prev = record.previousValue;
    return ListTile(
      key: Key('pr-${record.exerciseId}-${record.type.code}'),
      dense: true,
      contentPadding: EdgeInsets.zero,
      leading: const Icon(
        Icons.emoji_events_rounded,
        color: AppColors.accentAmber,
      ),
      title: Text(
        record.exerciseName,
        maxLines: 2,
        overflow: TextOverflow.ellipsis,
        style: const TextStyle(fontWeight: FontWeight.w700),
      ),
      subtitle: Text(
        '${record.type.label} · ${viDate(record.achievedOn)}'
        '${prev == null ? '' : ' · trước ${prValueText(record.type, prev)}'}',
      ),
      trailing: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 110),
        child: Text(
          prValueText(record.type, record.value),
          textAlign: TextAlign.right,
          style: const TextStyle(fontWeight: FontWeight.w800),
        ),
      ),
    );
  }
}
