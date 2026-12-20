import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/ui/gym_ui.dart';
import '../../../workout/program/application/program_providers.dart';
import '../../../workout/program/data/program_models.dart';
import '../../../workout/program/presentation/program_form_page.dart';
import '../application/insight_providers.dart';
import 'coach_card.dart';
import 'program_suggestion_sheet.dart';

/// Đầu tab Lịch tập: nhắc nhở, hoặc gợi ý giáo án khi chưa có giáo án.
class TrainingCoachCard extends ConsumerWidget {
  const TrainingCoachCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return CoachCard(
      insight: ref.watch(trainingInsightProvider),
      onRetry: () => ref.invalidate(trainingInsightProvider),
      onProfileFilled: () => ref.invalidate(trainingInsightProvider),
      suggestLabel: 'AI gợi ý giáo án cho bạn',
      onSuggest: () => suggestProgramWithAi(context, ref),
    );
  }
}

/// Mở bảng AI gợi ý giáo án → form tạo với bản nháp; lưu xong làm mới danh sách + thẻ AI.
Future<void> suggestProgramWithAi(BuildContext context, WidgetRef ref) async {
  final draft = await showProgramSuggestionSheet(context);
  if (draft == null || !context.mounted) return;
  final saved = await Navigator.of(context).push<ProgramDetail>(
    MaterialPageRoute(builder: (_) => ProgramFormPage(initialDraft: draft)),
  );
  if (saved == null || !context.mounted) return;
  ref.invalidate(myProgramsProvider);
  ref.invalidate(trainingInsightProvider);
}

/// Đầu tab Giáo án. Chưa có giáo án đang dùng (server trả `canSuggest`): thẻ mời AI gợi ý.
/// Đã có giáo án: một dòng gọn để tạo thêm giáo án bằng AI. Chưa đồng ý dữ liệu, AI tắt,
/// lỗi hay đang tải thì ẩn để không làm rối danh sách; nhắc nhở ở tab Lịch tập.
class ProgramSuggestBanner extends ConsumerWidget {
  const ProgramSuggestBanner({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final data = ref.watch(trainingInsightProvider).value;
    if (data == null ||
        data.evaluationError == 'AI_DISABLED' ||
        !data.personalizationEnabled) {
      return const SizedBox.shrink();
    }
    if (!data.canSuggest) {
      return Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: OutlinedButton.icon(
          key: const Key('program-ai-suggest-more'),
          onPressed: () => suggestProgramWithAi(context, ref),
          icon: const Icon(Icons.auto_awesome_rounded, size: 18),
          label: const Text('Tạo thêm giáo án bằng AI'),
        ),
      );
    }
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: GymCard(
        cardKey: const Key('program-ai-suggest-card'),
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const GymSectionHeader(
              icon: Icons.auto_awesome_rounded,
              title: 'Huấn luyện viên AI',
            ),
            const SizedBox(height: 8),
            const Text(
              'Bạn chưa có giáo án đang dùng. AI có thể gợi ý một giáo án theo hồ sơ và dụng cụ của bạn.',
            ),
            const SizedBox(height: 10),
            FilledButton.icon(
              key: const Key('program-ai-suggest'),
              onPressed: () => suggestProgramWithAi(context, ref),
              icon: const Icon(Icons.auto_awesome_rounded, size: 18),
              label: const Text('AI gợi ý giáo án cho bạn'),
            ),
          ],
        ),
      ),
    );
  }
}
