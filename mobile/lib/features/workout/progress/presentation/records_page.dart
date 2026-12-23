import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../log/presentation/log_detail_page.dart';
import '../../workout_widgets.dart';
import '../application/progress_providers.dart';
import '../data/progress_models.dart';

/// Kỷ lục cá nhân hiện tại, nhóm theo bài; server sắp mới lập gần nhất trước nên bài có kỷ lục
/// mới nhất đứng đầu. Kỷ lục lưu sẵn khi kết thúc buổi (bảng personal_records, docs/53 D6).
/// Chạm một dòng → mở buổi đã lập kỷ lục.
class RecordsPage extends ConsumerWidget {
  const RecordsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final records = ref.watch(workoutRecordsProvider);
    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'THÀNH TÍCH CỦA BẠN',
        title: 'Kỷ lục cá nhân',
      ),
      body: records.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(workoutRecordsProvider),
        ),
        data: (list) => list.isEmpty
            ? StatusMessage(
                key: const Key('records-empty'),
                icon: Icons.emoji_events_outlined,
                text: 'Chưa có kỷ lục nào. Hoàn thành một buổi tập để lập kỷ lục đầu tiên.',
              )
            : RefreshIndicator(
                color: GymColors.vibrantGreen,
                onRefresh: () => ref.refresh(workoutRecordsProvider.future),
                child: _RecordList(records: list),
              ),
      ),
    );
  }
}

class _RecordList extends StatelessWidget {
  const _RecordList({required this.records});

  final List<WorkoutRecord> records;

  @override
  Widget build(BuildContext context) {
    // Giữ thứ tự server; gom các dòng cùng bài.
    final byExercise = <String, List<WorkoutRecord>>{};
    for (final r in records) {
      byExercise.putIfAbsent(r.exerciseId, () => []).add(r);
    }
    return ListView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(16, 16, 16, 28),
      children: [
        for (final rows in byExercise.values)
          Padding(
            key: Key('record-ex-${rows.first.exerciseId}'),
            padding: const EdgeInsets.only(bottom: 12),
            child: GymCard(
              padding: const EdgeInsets.fromLTRB(16, 14, 8, 8),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    rows.first.exerciseName,
                    style: Theme.of(context).textTheme.titleMedium
                        ?.copyWith(fontWeight: FontWeight.w800),
                  ),
                  const SizedBox(height: 4),
                  for (final r in rows) _RecordRow(record: r),
                ],
              ),
            ),
          ),
      ],
    );
  }
}

class _RecordRow extends StatelessWidget {
  const _RecordRow({required this.record});

  final WorkoutRecord record;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final prev = record.previousValue;
    final logId = record.workoutLogId;
    return ListTile(
      key: Key('records-row-${record.exerciseId}-${record.type.code}'),
      dense: true,
      contentPadding: const EdgeInsets.only(right: 8),
      leading: const Icon(
        Icons.emoji_events_rounded,
        color: GymColors.carbsAmber,
      ),
      title: Text(
        prValueText(record.type, record.value),
        style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16),
      ),
      subtitle: Text(
        '${record.type.label} · ${viDate(record.achievedOn)}'
        '${prev == null ? '' : ' · trước ${prValueText(record.type, prev)}'}',
        style: TextStyle(color: scheme.onSurfaceVariant),
      ),
      trailing: logId == null ? null : const Icon(Icons.chevron_right_rounded),
      onTap: logId == null
          ? null
          : () => Navigator.of(
              context,
            ).push(MaterialPageRoute(builder: (_) => LogDetailPage(id: logId))),
    );
  }
}
