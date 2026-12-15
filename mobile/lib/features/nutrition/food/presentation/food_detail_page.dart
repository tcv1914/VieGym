import '../../../../core/ui/catalog_media.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/number_format.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../workout/workout_widgets.dart';
import '../application/food_list_controller.dart';
import '../data/food_models.dart';
import 'food_widgets.dart';

/// Chi tiết món: khẩu phần, kcal/P/C/F của đúng khẩu phần đó, nhãn tham khảo, nguồn dữ liệu.
class FoodDetailPage extends ConsumerWidget {
  const FoodDetailPage({super.key, required this.id, required this.title});

  final String id;
  final String title;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final food = ref.watch(foodDetailProvider(id));
    return GymScaffold(
      appBar: GymAppBar(eyebrow: 'THÔNG TIN DINH DƯỠNG', title: title),
      body: food.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(foodDetailProvider(id)),
        ),
        data: (d) => _FoodDetailView(food: d),
      ),
    );
  }
}

class _FoodDetailView extends StatelessWidget {
  const _FoodDetailView({required this.food});

  final FoodDetail food;

  @override
  Widget build(BuildContext context) {
    final f = food.summary;
    final textTheme = Theme.of(context).textTheme;
    final muted = textTheme.bodySmall?.copyWith(color: AppColors.textSecondary);
    final hasImage = f.imageUrl != null && f.imageUrl!.isNotEmpty;

    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.screenH,
        AppSpacing.lg,
        AppSpacing.screenH,
        AppSpacing.x3,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          GymCard(
            padding: const EdgeInsets.all(AppSpacing.lg + 2),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                for (final asset in food.media)
                  if (asset.url != f.imageUrl) CatalogViewer(asset),
                if (hasImage) ...[
                  Center(child: FoodImage(url: f.imageUrl, size: null)),
                  const SizedBox(height: AppSpacing.lg),
                ],
                Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            f.name,
                            style: textTheme.titleLarge?.copyWith(
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          if (food.nameEn != null &&
                              food.nameEn!.isNotEmpty) ...[
                            const SizedBox(height: 2),
                            Text(
                              food.nameEn!,
                              style: textTheme.bodyMedium?.copyWith(
                                color: AppColors.textSecondary,
                                fontStyle: FontStyle.italic,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                    FoodFavoriteButton(foodId: f.id, favorite: f.favorite),
                  ],
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: AppSpacing.sm,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    if (f.categoryName.isNotEmpty)
                      GymPill(
                        icon: Icons.category_outlined,
                        label: f.categoryName,
                        color: AppColors.textSecondary,
                      ),
                    if (f.estimated) const EstimatedBadge(),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          GymCard(
            padding: const EdgeInsets.all(AppSpacing.lg + 2),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const GymSectionHeader(
                  icon: Icons.local_dining_rounded,
                  title: 'Năng lượng & Đa lượng',
                ),
                const SizedBox(height: AppSpacing.md),
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: AppColors.surfaceNested,
                    borderRadius: BorderRadius.circular(14),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Khẩu phần: ${servingText(f)}',
                        key: const Key('food-serving'),
                        style: textTheme.labelLarge,
                      ),
                      const SizedBox(height: 4),
                      Text.rich(
                        key: const Key('food-kcal'),
                        TextSpan(
                          children: [
                            TextSpan(
                              text: formatViCompact(f.kcal, maxDecimals: 1),
                              style: textTheme.headlineMedium?.copyWith(
                                color: AppColors.nutritionCalories,
                                fontWeight: FontWeight.w900,
                              ),
                            ),
                            TextSpan(
                              text: ' kcal',
                              style: textTheme.titleSmall?.copyWith(
                                color: AppColors.textSecondary,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                _macroRow(
                  context,
                  'Chất đạm (protein)',
                  f.protein,
                  AppColors.nutritionProtein,
                ),
                const Divider(height: AppSpacing.lg),
                _macroRow(
                  context,
                  'Chất bột đường (carb)',
                  f.carbs,
                  AppColors.nutritionCarbs,
                ),
                const Divider(height: AppSpacing.lg),
                _macroRow(
                  context,
                  'Chất béo (fat)',
                  f.fat,
                  AppColors.nutritionFat,
                ),
                if (f.gramsPerServing == null)
                  Padding(
                    padding: const EdgeInsets.only(top: AppSpacing.md),
                    child: Text(
                      'Nguồn không ghi khối lượng của 1 phần; cùng tên món ở nơi khác '
                      'có thể là phần ăn khác.',
                      style: muted,
                    ),
                  ),
                if (f.estimated)
                  Padding(
                    padding: const EdgeInsets.only(top: AppSpacing.md),
                    child: Text(
                      'Đây là giá trị tham khảo (ước tính), có thể chênh lệch theo cách '
                      'chế biến và khẩu phần thực tế.',
                      key: const Key('food-estimated-note'),
                      style: muted,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          Container(
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              color: AppColors.surfaceNested,
              borderRadius: BorderRadius.circular(14),
              border: Border.all(color: AppColors.borderSubtle),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Nguồn dữ liệu: ${food.dataSource ?? 'Chưa ghi nguồn'}',
                  key: const Key('food-source'),
                  style: textTheme.labelLarge,
                ),
                if (food.sourceNote != null &&
                    food.sourceNote!.trim().isNotEmpty) ...[
                  const SizedBox(height: 4),
                  Text(food.sourceNote!, style: muted),
                ],
                if (food.sourceUrl != null) ...[
                  const SizedBox(height: 4),
                  SelectableText(
                    food.sourceUrl!,
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.information,
                    ),
                  ),
                ],
                if (hasImage) ...[
                  const SizedBox(height: 6),
                  Text('Ảnh thuộc bản quyền của nguồn.', style: muted),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _macroRow(
    BuildContext context,
    String label,
    double grams,
    Color dotColor,
  ) {
    final textTheme = Theme.of(context).textTheme;
    return Row(
      children: [
        Container(
          width: 9,
          height: 9,
          decoration: BoxDecoration(color: dotColor, shape: BoxShape.circle),
        ),
        const SizedBox(width: 10),
        Expanded(child: Text(label, style: textTheme.bodyMedium)),
        Text(
          gramText(grams),
          style: textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w800),
        ),
      ],
    );
  }
}
