import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_theme.dart';

double _lum(Color c) {
  double ch(double v) =>
      v <= 0.03928 ? v / 12.92 : math.pow((v + 0.055) / 1.055, 2.4).toDouble();
  return 0.2126 * ch(c.r) + 0.7152 * ch(c.g) + 0.0722 * ch(c.b);
}

double contrast(Color a, Color b) {
  final l1 = _lum(a), l2 = _lum(b);
  return (math.max(l1, l2) + 0.05) / (math.min(l1, l2) + 0.05);
}

void main() {
  final theme = AppTheme.light();

  test('ColorScheme and scaffold use tokens', () {
    expect(theme.colorScheme.primary, AppColors.primary);
    expect(theme.colorScheme.error, AppColors.error);
    expect(theme.scaffoldBackgroundColor, AppColors.backgroundPrimary);
  });

  test('buttons use tokens', () {
    final filled = theme.filledButtonTheme.style!;
    expect(filled.backgroundColor!.resolve({}), AppColors.primary);
    expect(filled.foregroundColor!.resolve({}), AppColors.textOnPrimary);
    final outlined = theme.outlinedButtonTheme.style!;
    expect(outlined.foregroundColor!.resolve({}), AppColors.textPrimary);
    expect(outlined.side!.resolve({})!.color, AppColors.borderStrong);
    final text = theme.textButtonTheme.style!;
    expect(text.backgroundColor!.resolve({}), Colors.transparent);
  });

  test('contrast textPrimary / surfacePrimary >= 7', () {
    expect(
      contrast(AppColors.textPrimary, AppColors.surfacePrimary),
      greaterThanOrEqualTo(7),
    );
  });

  test('contrast textOnPrimary / primary and pressed meet AA', () {
    expect(
      contrast(AppColors.textOnPrimary, AppColors.primary),
      greaterThanOrEqualTo(4.5),
    );
    expect(
      contrast(AppColors.textOnPrimary, AppColors.primaryPressed),
      greaterThanOrEqualTo(4.5),
    );
    expect(
      contrast(AppColors.success, AppColors.surfacePrimary),
      greaterThanOrEqualTo(4.5),
    );
  });

  test('nutrition tokens are distinct', () {
    final set = {
      AppColors.nutritionCalories,
      AppColors.nutritionProtein,
      AppColors.nutritionCarbs,
      AppColors.nutritionFat,
      AppColors.nutritionFiber,
      AppColors.nutritionWater,
    };
    // Fiber = accentGreen = primary family by design; others must differ.
    expect(set.length, 6);
  });
}
