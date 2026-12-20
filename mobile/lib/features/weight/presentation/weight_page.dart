import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../../core/format/number_format.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../application/weight_providers.dart';
import 'weight_form_sheet.dart';
import 'weight_trend_card.dart';

/// Cân nặng (UAT 16): xu hướng 30 ngày + lịch sử `GET /weight-logs` + "Cập nhật cân nặng".
class WeightPage extends ConsumerWidget {
  const WeightPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final logs = ref.watch(weightLogsProvider);
    return GymScaffold(
      appBar: const GymAppBar(eyebrow: 'TIẾN ĐỘ CƠ THỂ', title: 'Cân nặng'),
      floatingActionButton: FloatingActionButton.extended(
        key: const Key('weight-add'),
        heroTag: 'weight-add-fab',
        onPressed: () => showWeightUpdate(context, ref),
        icon: const Icon(Icons.add_rounded),
        label: const Text(
          'Cập nhật cân nặng',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
      body: RefreshIndicator(
        color: AppColors.primary,
        onRefresh: () async {
          ref.invalidate(weightTrendProvider);
          ref.invalidate(weightLogsProvider);
          await ref.read(weightLogsProvider.future);
        },
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 96),
          children: [
            const WeightTrendCard(days: 30),
            const SizedBox(height: 14),
            ...logs.when(
              skipLoadingOnRefresh: true,
              loading: () => const [
                Padding(
                  padding: EdgeInsets.all(32),
                  child: Center(child: CircularProgressIndicator()),
                ),
              ],
              error: (e, _) => [
                GymCard(
                  child: Column(
                    children: [
                      Text(friendlyError(e, fallback: 'Không tải được nhật ký cân nặng.'), key: const Key('weight-error')),
                      FilledButton.tonalIcon(
                        onPressed: () => ref.invalidate(weightLogsProvider),
                        icon: const Icon(Icons.refresh_rounded, size: 18),
                        label: const Text('Thử lại'),
                      ),
                    ],
                  ),
                ),
              ],
              data: (items) => items.isEmpty
                  ? const [
                      GymCard(
                        cardKey: Key('weight-empty'),
                        child: Text('Chưa có lần cân nào.'),
                      ),
                    ]
                  : [
                      for (final log in items)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 10),
                          child: GymCard(
                            padding: EdgeInsets.zero,
                            child: ListTile(
                              key: Key('weight-item-${isoDate(log.logDate)}'),
                              leading: const Icon(Icons.scale_outlined),
                              title: Text(
                                '${formatViCompact(log.weightKg, maxDecimals: 1)} kg',
                                style: const TextStyle(
                                  fontWeight: FontWeight.w800,
                                ),
                              ),
                              subtitle: Text(
                                [
                                  '${viWeekday(log.logDate)}, ${viDate(log.logDate)}',
                                  if (log.note?.trim().isNotEmpty == true) log.note!.trim(),
                                ].join('\n'),
                              ),
                            ),
                          ),
                        ),
                    ],
            ),
          ],
        ),
      ),
    );
  }
}
