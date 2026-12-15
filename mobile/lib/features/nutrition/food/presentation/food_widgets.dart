import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/number_format.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/ui/favorite_button.dart';
import '../../../../core/ui/gym_ui.dart';
import '../application/food_list_controller.dart';
import '../data/food_models.dart';

/// Ảnh món (dữ liệu cũ của thực đơn). Null/lỗi mạng/lỗi ảnh → biểu tượng, số liệu vẫn hiện.
class FoodImage extends StatelessWidget {
  const FoodImage({super.key, required this.url, this.size = 60});

  final String? url;

  /// null = rộng hết chỗ (màn chi tiết).
  final double? size;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(size == null ? AppRadius.card : 14);
    final placeholder = Container(
      key: const Key('food-image-placeholder'),
      width: size ?? double.infinity,
      height: size ?? 170,
      decoration: BoxDecoration(
        color: AppColors.surfaceNested,
        borderRadius: radius,
        border: Border.all(color: AppColors.borderSubtle),
      ),
      child: Icon(
        Icons.restaurant_rounded,
        color: AppColors.textTertiary,
        size: size == null ? 44 : 26,
      ),
    );
    final src = url;
    if (src == null || src.isEmpty) return placeholder;
    return Container(
      width: size,
      height: size,
      constraints: size == null
          ? const BoxConstraints(maxHeight: 220, minHeight: 140)
          : null,
      decoration: BoxDecoration(
        color: AppColors.surfacePrimary,
        borderRadius: radius,
        border: Border.all(color: AppColors.borderDefault),
      ),
      clipBehavior: Clip.antiAlias,
      child: Image.network(
        src,
        width: size,
        height: size,
        fit: size == null ? BoxFit.contain : BoxFit.cover,
        cacheWidth: size == null ? null : 180,
        errorBuilder: (context, error, stackTrace) => placeholder,
      ),
    );
  }
}

String kcalText(double kcal) => '${formatViCompact(kcal, maxDecimals: 1)} kcal';

String gramText(double g) => '${formatViCompact(g)} g';

/// "1 tô (350 g)" / "1 phần" ; shape cũ: "1 bát (500 g)".
String servingText(FoodSummary f) {
  final s = f.serving;
  if (s != null) {
    final base = '${formatViCompact(s.amount)} ${s.unit}';
    final g = s.gramsPerServing;
    return g == null ? base : '$base (${formatViCompact(g)} g)';
  }
  final desc = f.servingDescription ?? '1 phần';
  final size = f.servingSize;
  if (size == null || f.servingUnit == null) return desc;
  return '$desc (${formatViCompact(size)} ${f.servingUnit})';
}

/// "Đạm 25 g · Bột đường 55 g · Béo 12 g"
String macroLine(FoodSummary f) =>
    'Đạm ${gramText(f.protein)} · Bột đường ${gramText(f.carbs)} · Béo ${gramText(f.fat)}';

/// Nhãn "Giá trị tham khảo" khi `estimated` (API_specs §5).
class EstimatedBadge extends StatelessWidget {
  const EstimatedBadge({super.key});

  @override
  Widget build(BuildContext context) => Tooltip(
    message: 'Số liệu ước tính, chỉ mang tính tham khảo',
    child: Container(
      key: const Key('food-estimated'),
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: AppColors.informationSoft,
        borderRadius: BorderRadius.circular(AppRadius.pill),
        border: Border.all(color: AppColors.informationBorder),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(
            Icons.info_outline_rounded,
            size: 12,
            color: AppColors.information,
          ),
          const SizedBox(width: 4),
          Text(
            'Giá trị tham khảo',
            style: Theme.of(context).textTheme.labelSmall
                ?.copyWith(color: AppColors.information),
          ),
        ],
      ),
    ),
  );
}

/// Một chỉ số macro: chấm màu theo §11.2 + nhãn + số (màu không là tín hiệu duy nhất).
class MacroValue extends StatelessWidget {
  const MacroValue({
    super.key,
    required this.label,
    required this.grams,
    required this.color,
  });

  final String label;
  final double grams;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 8,
          height: 8,
          decoration: BoxDecoration(color: color, shape: BoxShape.circle),
        ),
        const SizedBox(width: 4),
        Text(
          '$label ',
          style: textTheme.labelSmall?.copyWith(color: AppColors.textTertiary),
        ),
        Text(
          gramText(grams),
          style: textTheme.labelMedium?.copyWith(color: AppColors.textPrimary),
        ),
      ],
    );
  }
}

/// Đạm / Bột đường / Béo một dòng.
class MacroRow extends StatelessWidget {
  const MacroRow({super.key, required this.food});

  final FoodSummary food;

  @override
  Widget build(BuildContext context) => Wrap(
    spacing: AppSpacing.md,
    runSpacing: 4,
    children: [
      MacroValue(
        label: 'Đạm',
        grams: food.protein,
        color: AppColors.nutritionProtein,
      ),
      MacroValue(
        label: 'Bột đường',
        grams: food.carbs,
        color: AppColors.nutritionCarbs,
      ),
      MacroValue(label: 'Béo', grams: food.fat, color: AppColors.nutritionFat),
    ],
  );
}

/// Trái tim yêu thích của một món; trạng thái dùng chung mọi màn trong phiên.
class FoodFavoriteButton extends ConsumerWidget {
  const FoodFavoriteButton({
    super.key,
    required this.foodId,
    required this.favorite,
    this.compact = false,
  });

  final String foodId;
  final bool favorite;
  final bool compact;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final current = ref.watch(foodFavoritesProvider)[foodId] ?? favorite;
    return FavoriteButton(
      key: Key('food-fav-$foodId'),
      favorite: current,
      compact: compact,
      onToggle: () =>
          ref.read(foodFavoritesProvider.notifier).toggle(foodId, current),
    );
  }
}

/// Thẻ món: tên, nhóm · khẩu phần, kcal nổi bật (màu chữ chính), P/C/F, nhãn tham khảo.
class NutritionRing extends StatelessWidget {
  const NutritionRing(this.food, {super.key});
  final FoodSummary food;

  @override
  Widget build(BuildContext context) {
    final grams = [food.protein, food.carbs, food.fat];
    return Semantics(
      label: 'Đạm, tinh bột và chất béo theo khối lượng',
      child: CustomPaint(
        painter: _RingPainter(grams),
        child: const SizedBox.square(
          dimension: 52,
          child: Icon(Icons.restaurant, size: 19, color: AppColors.primary),
        ),
      ),
    );
  }
}

class _RingPainter extends CustomPainter {
  _RingPainter(this.values);
  final List<double> values;

  @override
  void paint(Canvas canvas, Size size) {
    final total = values.reduce((a, b) => a + b);
    if (total <= 0) return;
    const colors = [AppColors.primary, Color(0xff4889c4), Color(0xffedaa40)];
    var start = -math.pi / 2;
    final paint = Paint()..style = PaintingStyle.stroke..strokeWidth = 6;
    for (var i = 0; i < values.length; i++) {
      final sweep = 2 * math.pi * values[i] / total;
      paint.color = colors[i];
      canvas.drawArc((Offset.zero & size).deflate(4), start, sweep, false, paint);
      start += sweep;
    }
  }

  @override
  bool shouldRepaint(_RingPainter old) => old.values != values;
}

class FoodCard extends StatelessWidget {
  const FoodCard({
    super.key,
    required this.food,
    required this.onTap,
    this.trailing,
  });

  final FoodSummary food;
  final VoidCallback onTap;

  /// Mặc định là nút yêu thích.
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final f = food;
    final textTheme = Theme.of(context).textTheme;
    final meta = [
      if (f.categoryName.isNotEmpty) f.categoryName,
      servingText(f),
    ].join(' · ');
    return GymCard(
      cardKey: Key('food-${f.id}'),
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.lg,
        AppSpacing.md,
        AppSpacing.xs,
        AppSpacing.md,
      ),
      onTap: onTap,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (f.imageUrl?.isNotEmpty == true)
            FoodImage(url: f.imageUrl, size: 52)
          else
            NutritionRing(f),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  f.name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  meta,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: 4,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    Text.rich(
                      TextSpan(
                        children: [
                          TextSpan(
                            text: formatViCompact(f.kcal, maxDecimals: 1),
                            style: textTheme.titleMedium?.copyWith(
                              color: AppColors.nutritionCalories,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          TextSpan(
                            text: ' kcal',
                            style: textTheme.labelMedium?.copyWith(
                              color: AppColors.textSecondary,
                            ),
                          ),
                        ],
                      ),
                    ),
                    if (f.estimated) const EstimatedBadge(),
                  ],
                ),
                const SizedBox(height: 6),
                MacroRow(food: f),
              ],
            ),
          ),
          trailing ??
              FoodFavoriteButton(
                foodId: f.id,
                favorite: f.favorite,
                compact: true,
              ),
        ],
      ),
    );
  }
}
