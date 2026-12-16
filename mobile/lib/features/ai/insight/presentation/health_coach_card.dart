import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../application/insight_providers.dart';
import 'coach_card.dart';

/// Thẻ "Đánh giá sức khỏe AI" ở cuối Trang chủ: một đánh giá chung dựa trên tập luyện,
/// ăn uống hằng ngày, cân nặng và hồ sơ. Ẩn khi AI tắt.
class HealthCoachCard extends ConsumerWidget {
  const HealthCoachCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return CoachCard(
      insight: ref.watch(healthInsightProvider),
      onRetry: () => ref.invalidate(healthInsightProvider),
      onRefresh: ref.read(healthInsightProvider.notifier).refreshEvaluation,
      onProfileFilled: () => ref.invalidate(healthInsightProvider),
      title: 'Đánh giá sức khỏe AI',
      subtitle: 'Dựa trên tập luyện, ăn uống, cân nặng và hồ sơ của bạn.',
      cardKey: const Key('health-coach-card'),
      emptyText:
          'Chưa đủ dữ liệu để đánh giá. Hãy ghi buổi tập, thực đơn hoặc cân nặng.',
      emptyKey: const Key('health-coach-empty'),
    );
  }
}
