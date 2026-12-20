import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/number_format.dart';
import '../../../core/network/error_text.dart';
import '../../../core/ui/gym_ui.dart';
import '../application/weight_providers.dart';
import '../data/weight_models.dart';
import 'weight_chart.dart';

/// Biểu đồ xu hướng cân nặng [days] ngày từ `GET /weight-logs/trend`. Dưới 2 điểm → báo
/// "chưa đủ dữ liệu", không tự suy xu hướng.
class WeightTrendCard extends ConsumerWidget {
  const WeightTrendCard({super.key, this.days = 30});

  final int days;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(weightTrendProvider(days));
    return GymCard(
      cardKey: const Key('weight-trend-card'),
      padding: const EdgeInsets.fromLTRB(12, 16, 16, 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(left: 6, bottom: 10),
            child: GymSectionHeader(
              icon: Icons.show_chart_rounded,
              title: 'Cân nặng $days ngày',
            ),
          ),
          ...async.when(
            skipLoadingOnRefresh: true,
            loading: () => const [
              Padding(
                padding: EdgeInsets.all(24),
                child: Center(child: CircularProgressIndicator()),
              ),
            ],
            error: (e, _) => [
              Text(friendlyError(e, fallback: 'Không tải được xu hướng cân nặng.'), key: const Key('weight-trend-error')),
              TextButton.icon(
                onPressed: () => ref.invalidate(weightTrendProvider(days)),
                icon: const Icon(Icons.refresh_rounded, size: 18),
                label: const Text('Thử lại'),
              ),
            ],
            data: (t) => _data(context, t),
          ),
        ],
      ),
    );
  }

  List<Widget> _data(BuildContext context, WeightTrend t) {
    if (!t.sufficientData) {
      return const [
        Padding(
          padding: EdgeInsets.all(8),
          child: Text(
            'Chưa đủ dữ liệu để xem xu hướng. Hãy cập nhật cân nặng thêm vài lần.',
            key: Key('weight-trend-insufficient'),
          ),
        ),
      ];
    }
    final change = t.changeKg ?? 0;
    final icon = switch (t.direction) {
      'UP' => Icons.trending_up_rounded,
      'DOWN' => Icons.trending_down_rounded,
      _ => Icons.trending_flat_rounded,
    };
    return [
      WeightChart(logs: t.points, from: t.from, to: t.to),
      const SizedBox(height: 8),
      Row(
        children: [
          Icon(icon, size: 20),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              '${change > 0 ? '+' : ''}${formatViCompact(change, maxDecimals: 1)} kg '
              'so với đầu kỳ',
              key: const Key('weight-trend-change'),
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ),
    ];
  }
}
