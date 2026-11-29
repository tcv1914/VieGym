import 'package:flutter/material.dart';

import '../../../../core/ui/gym_ui.dart';
import '../../log/data/log_models.dart';
import '../../log/presentation/log_format.dart';

/// "62,5 kg" / "12 lần".
String recordValueText(RecordType type, double value) =>
    '${kgText(value)} ${type.unit}';

/// "Tạ cao nhất: 62,5 kg, trước 60 kg" (không có "trước" nếu server không gửi).
String recordText(LogRecord r) {
  final prev = r.previousValue;
  final head = '${r.type.label}: ${recordValueText(r.type, r.value)}';
  return prev == null ? head : '$head, trước ${recordValueText(r.type, prev)}';
}

/// Huy hiệu kỷ lục mới cạnh tên bài trong chi tiết buổi tập.
class RecordBadge extends StatelessWidget {
  const RecordBadge({super.key, required this.record});

  final LogRecord record;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: Key('record-${record.exerciseId}-${record.type.code}'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 7),
      decoration: BoxDecoration(
        color: GymColors.accentLime.withValues(alpha: 0.28),
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: GymColors.carbsAmber.withValues(alpha: 0.5),
        ),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(
            Icons.emoji_events_rounded,
            size: 18,
            color: GymColors.carbsAmber,
          ),
          const SizedBox(width: 6),
          Flexible(
            child: Text.rich(
              TextSpan(
                children: [
                  const TextSpan(
                    text: 'Kỷ lục mới  ',
                    style: TextStyle(fontWeight: FontWeight.w800),
                  ),
                  TextSpan(text: recordText(record)),
                ],
              ),
              style: const TextStyle(fontSize: 12.5, height: 1.3),
            ),
          ),
        ],
      ),
    );
  }
}

/// Hộp chúc mừng ngay sau khi lưu mà có kỷ lục. Không làm gì nếu [records] rỗng.
Future<void> showNewRecordsDialog(
  BuildContext context,
  List<LogRecord> records,
) async {
  if (records.isEmpty) return;
  await showDialog<void>(
    context: context,
    builder: (context) => AlertDialog(
      key: const Key('records-dialog'),
      icon: const Icon(
        Icons.emoji_events_rounded,
        size: 40,
        color: GymColors.carbsAmber,
      ),
      title: const Text('Chúc mừng! Kỷ lục mới'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            for (final r in records)
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Text.rich(
                  TextSpan(
                    children: [
                      TextSpan(
                        text: '${r.exerciseName}\n',
                        style: const TextStyle(fontWeight: FontWeight.w800),
                      ),
                      TextSpan(text: recordText(r)),
                    ],
                  ),
                ),
              ),
          ],
        ),
      ),
      actions: [
        FilledButton(
          key: const Key('records-ok'),
          onPressed: () => Navigator.pop(context),
          child: const Text('Tuyệt vời'),
        ),
      ],
    ),
  );
}
