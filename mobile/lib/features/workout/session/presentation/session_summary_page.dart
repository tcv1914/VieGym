import 'package:flutter/material.dart';

import '../../../../core/ui/gym_ui.dart';
import '../../log/data/log_models.dart';
import '../../log/presentation/log_detail_page.dart';
import '../../workout_widgets.dart';

/// MH17/18: tổng kết ngay sau khi kết thúc buổi (kết quả của finish).
class SessionSummaryPage extends StatelessWidget {
  const SessionSummaryPage({super.key, required this.log});

  final LogDetail log;

  @override
  Widget build(BuildContext context) {
    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'HOÀN THÀNH',
        title: 'Tổng kết buổi tập',
      ),
      body: LogDetailView(
        log: log,
        footer: Padding(
          padding: const EdgeInsets.only(top: 16),
          child: BusyButton(
            key: const Key('session-summary-done'),
            busy: false,
            onPressed: () =>
                Navigator.of(context).popUntil((r) => r.isFirst),
            label: 'Xong',
          ),
        ),
      ),
    );
  }
}
