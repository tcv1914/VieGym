import 'package:flutter/material.dart';

import '../../../core/ui/gym_ui.dart';

/// Ảnh nhỏ trên thẻ danh sách. URL null/lỗi → icon, không để ô trống hay crash.
class ExerciseThumbnail extends StatelessWidget {
  const ExerciseThumbnail({super.key, required this.url, this.size = 60});

  final String? url;
  final double size;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final placeholder = Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: GymColors.vibrantGreen.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(14),
      ),
      child: const Icon(
        Icons.fitness_center_rounded,
        color: GymColors.vibrantGreen,
        size: 26,
      ),
    );
    final src = url;
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: scheme.outlineVariant.withValues(alpha: 0.5)),
      ),
      clipBehavior: Clip.antiAlias,
      child: src == null || src.isEmpty
          ? placeholder
          : Image.network(
              src,
              width: size,
              height: size,
              fit: BoxFit.cover,
              // Ảnh 180×180: giải mã nhỏ cho thẻ danh sách.
              cacheWidth: 180,
              errorBuilder: (context, error, stackTrace) => placeholder,
            ),
    );
  }
}
