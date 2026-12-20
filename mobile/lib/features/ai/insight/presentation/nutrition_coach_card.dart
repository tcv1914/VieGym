import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../nutrition/meal/application/meal_plan_controller.dart';
import '../../../nutrition/meal/data/meal_models.dart';
import '../application/insight_providers.dart';
import 'coach_card.dart';
import 'meal_suggestion_sheet.dart';

/// Đầu tab Thực đơn, gắn với ngày đang xem: nhắc nhở + đánh giá, hoặc gợi ý thực đơn.
class NutritionCoachCard extends ConsumerWidget {
  const NutritionCoachCard({super.key, required this.plan});

  final MealPlan plan;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final provider = nutritionInsightProvider(plan.date);
    // Thêm/sửa/xóa món (kể cả sửa khẩu phần, số món không đổi) làm nhắc nhở cũ đi: tải lại
    // (đánh giá AI vẫn lấy từ cache của ngày).
    ref.listen(
      mealPlanProvider.select(
        (s) => s.plan == null
            ? null
            : (s.plan!.entryCount, s.plan!.consumed.kcal.round()),
      ),
      (prev, next) {
        if (prev != null && next != null && prev != next) {
          ref.invalidate(provider);
        }
      },
    );
    return CoachCard(
      insight: ref.watch(provider),
      onRetry: () => ref.invalidate(provider),
      onProfileFilled: () => ref.invalidate(provider),
      suggestLabel: 'AI gợi ý thực đơn',
      onSuggest: () async {
        final applied = await showMealSuggestionSheet(context, plan);
        if (applied == true) ref.invalidate(provider);
      },
    );
  }
}
