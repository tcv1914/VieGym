import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../log/presentation/log_detail_page.dart';
import '../../log/presentation/log_form_page.dart';
import '../../log/presentation/log_format.dart';
import '../application/progress_providers.dart';
import '../data/progress_models.dart';
import 'progress_chart.dart';

/// Mục "Tiến bộ của bạn" trong chi tiết bài tập (docs/42 §5): chọn chỉ số và khoảng ngày,
/// vẽ biểu đồ từ `/exercises/{id}/progress`, chạm một chấm để mở buổi tập đó.
class ProgressSection extends ConsumerStatefulWidget {
  const ProgressSection({super.key, required this.exerciseId, this.clock});

  final String exerciseId;

  /// Hôm nay, để test cố định ngày.
  final DateTime Function()? clock;

  static const rangeDays = [30, 90, 365];

  @override
  ConsumerState<ProgressSection> createState() => _ProgressSectionState();
}

class _ProgressSectionState extends ConsumerState<ProgressSection> {
  ProgressMetric _metric = ProgressMetric.maxWeight;
  int _days = 90;

  DateTime _today() => dateOnly((widget.clock ?? DateTime.now)());

  @override
  Widget build(BuildContext context) {
    final query = ProgressQuery(widget.exerciseId, _days, _today());
    final progress = ref.watch(exerciseProgressProvider(query));
    return GymCard(
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.show_chart_rounded,
            title: 'Tiến bộ của bạn',
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            children: [
              for (final d in ProgressSection.rangeDays)
                ChoiceChip(
                  key: Key('progress-range-$d'),
                  label: Text('$d ngày'),
                  selected: _days == d,
                  onSelected: (_) => setState(() => _days = d),
                ),
            ],
          ),
          const SizedBox(height: 12),
          progress.when(
            skipLoadingOnRefresh: false,
            loading: () => const SizedBox(
              height: 120,
              child: Center(child: CircularProgressIndicator()),
            ),
            error: (e, _) => Column(
              children: [
                Text(e.toString(), key: const Key('progress-error')),
                TextButton.icon(
                  onPressed: () =>
                      ref.invalidate(exerciseProgressProvider(query)),
                  icon: const Icon(Icons.refresh_rounded, size: 18),
                  label: const Text('Thử lại'),
                ),
              ],
            ),
            data: (data) => _body(context, data, query),
          ),
        ],
      ),
    );
  }

  Widget _body(BuildContext context, ExerciseProgress data, ProgressQuery q) {
    if (data.points.isEmpty) return const ProgressEmpty();

    // Bài không tạ chỉ có "Số lần"; người dùng chưa chọn thì tự về chỉ số hợp lệ.
    final metrics = data.weighted
        ? ProgressMetric.values
        : const [ProgressMetric.reps];
    final metric = metrics.contains(_metric) ? _metric : metrics.first;
    final values = [
      for (final p in data.points)
        if (metric.valueOf(p) != null) metric.valueOf(p)!,
    ];
    final scheme = Theme.of(context).colorScheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (metrics.length > 1)
          Wrap(
            spacing: 8,
            children: [
              for (final m in metrics)
                ChoiceChip(
                  key: Key('progress-metric-${m.name}'),
                  label: Text(m.label),
                  selected: metric == m,
                  onSelected: (_) => setState(() => _metric = m),
                ),
            ],
          ),
        const SizedBox(height: 12),
        if (values.isEmpty)
          Text(
            'Chưa có dữ liệu cho chỉ số này trong khoảng đã chọn.',
            key: const Key('progress-metric-empty'),
            style: TextStyle(color: scheme.onSurfaceVariant),
          )
        else ...[
          ProgressChart(
            points: data.points,
            metric: metric,
            from: q.from,
            to: q.to,
            onPointTap: (p) => Navigator.of(context).push(
              MaterialPageRoute(
                builder: (_) => LogDetailPage(id: p.workoutLogId),
              ),
            ),
          ),
          const SizedBox(height: 8),
          Text(
            '${data.points.length} buổi · mới nhất ${kgText(values.last)} ${metric.unit} · '
            'cao nhất ${kgText(values.reduce((a, b) => a > b ? a : b))} ${metric.unit}. '
            'Chạm một chấm để mở buổi tập.',
            key: const Key('progress-summary'),
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: scheme.onSurfaceVariant,
            ),
          ),
        ],
      ],
    );
  }
}

/// Chưa có buổi nào cho bài này trong khoảng: gợi ý bắt đầu tập tự do.
class ProgressEmpty extends StatelessWidget {
  const ProgressEmpty({super.key});

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Column(
      key: const Key('progress-empty'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Chưa có dữ liệu. Ghi một buổi có bài này để thấy biểu đồ tiến bộ.',
          style: TextStyle(color: scheme.onSurfaceVariant),
        ),
        const SizedBox(height: 10),
        FilledButton.icon(
          key: const Key('progress-free'),
          onPressed: () => Navigator.of(context).push(
            MaterialPageRoute(builder: (_) => const LogFormPage.free()),
          ),
          icon: const Icon(Icons.bolt_rounded),
          label: const Text('Tập tự do'),
        ),
      ],
    );
  }
}
