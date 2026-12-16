import 'package:flutter/material.dart';

import '../../../core/format/number_format.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../data/health_models.dart';

/// Hiển thị kết quả backend đã tính (BMI, BMR, TDEE, mục tiêu dinh dưỡng) hoặc lý do chưa đủ
/// điều kiện. Không tính lại gì ở đây.
class HealthResultView extends StatelessWidget {
  const HealthResultView({super.key, required this.result});

  final HealthResult result;

  @override
  Widget build(BuildContext context) {
    final m = result.metrics;
    final target = result.nutritionTarget;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: _Stat(label: 'BMI', value: m.bmi, decimals: 2)),
            const SizedBox(width: 10),
            Expanded(
              child: _Stat(label: 'BMR', value: m.bmrKcal, unit: 'kcal'),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: _Stat(label: 'TDEE', value: m.tdeeKcal, unit: 'kcal'),
            ),
          ],
        ),
        const SizedBox(height: 12),
        if (target != null)
          GymCard(
            cardKey: const Key('health-target'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Mục tiêu dinh dưỡng mỗi ngày',
                  style: Theme.of(context).textTheme.titleSmall,
                ),
                const SizedBox(height: 6),
                Text(
                  '${formatVi(target.caloriesKcal, decimals: 0)} kcal',
                  key: const Key('health-target-kcal'),
                  style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                    fontWeight: FontWeight.w800,
                    color: AppColors.primaryPressed,
                  ),
                ),
                const SizedBox(height: 10),
                Row(
                  children: [
                    _Macro(label: 'Đạm', grams: target.proteinG),
                    _Macro(label: 'Tinh bột', grams: target.carbsG),
                    _Macro(label: 'Chất béo', grams: target.fatG),
                  ],
                ),
              ],
            ),
          )
        else
          GymCard(
            cardKey: const Key('health-incomplete'),
            color: AppColors.warningSoft,
            borderColor: AppColors.warningBorder,
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Icon(
                  Icons.info_outline_rounded,
                  color: AppColors.warning,
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    incompleteReasonText(result.incompleteReason),
                    key: const Key('health-incomplete-text'),
                    style: const TextStyle(height: 1.4),
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({
    required this.label,
    required this.value,
    this.unit,
    this.decimals = 0,
  });

  final String label;
  final double? value;
  final String? unit;
  final int decimals;

  @override
  Widget build(BuildContext context) => GymCard(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 14),
    child: Column(
      children: [
        Text(label, style: Theme.of(context).textTheme.labelMedium),
        const SizedBox(height: 4),
        FittedBox(
          fit: BoxFit.scaleDown,
          child: Text(
            value == null ? '—' : formatVi(value!, decimals: decimals),
            key: Key('stat-$label'),
            maxLines: 1,
            style: Theme.of(
              context,
            ).textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800),
          ),
        ),
        if (unit != null && value != null)
          Text(unit!, style: Theme.of(context).textTheme.bodySmall),
      ],
    ),
  );
}

class _Macro extends StatelessWidget {
  const _Macro({required this.label, required this.grams});

  final String label;
  final double grams;

  @override
  Widget build(BuildContext context) => Expanded(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: Theme.of(context).textTheme.bodySmall),
        Text(
          '${formatVi(grams, decimals: 0)} g',
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ],
    ),
  );
}
