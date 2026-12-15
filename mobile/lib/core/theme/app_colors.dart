import 'package:flutter/material.dart';

/// Token màu VieGym (nguồn duy nhất). Giá trị theo docs/50 §2: xanh lá, nền sáng.
/// Biến thể Soft (~12% opacity) và Border (~28% opacity) được trộn sẵn trên nền trắng.
abstract final class AppColors {
  // Nền
  static const backgroundPrimary = Color(0xFFF3F7F4);
  static const backgroundDeep = Color(0xFFE3ECE6);
  static const backgroundSecondary = Color(0xFFEAF1EC);

  // Surface
  static const surfacePrimary = Color(0xFFFFFFFF);
  static const surfaceElevated = Color(0xFFFFFFFF);
  static const surfaceNested = Color(0xFFF4F7F5);
  static const surfaceInput = Color(0xFFF1F5F2);

  // Brand
  static const primary = Color(
    0xFF15803D,
  ); // 5.0:1 với chữ trắng (AA); #16A34A chỉ 3.3:1
  static const primaryHover = Color(0xFF16A34A);
  static const primaryHighlight = Color(0xFF22C55E);
  static const primaryPressed = Color(0xFF166534);
  static const primaryDark = Color(0xFF14532D);
  static const primarySoft = Color(0xFFDCFCE7);
  static const primaryBorder = Color(0xFF86EFAC);
  static const primarySurface = Color(0xFFF0FDF4);
  static const textOnPrimary = Color(0xFFFFFFFF);

  // Chữ
  static const textPrimary = Color(0xFF0F1A14);
  static const textSecondary = Color(0xFF4B5A52);
  static const textTertiary = Color(0xFF6B7A72);
  static const textDisabled = Color(0xFFA3AFA8);
  static const textInverse = Color(0xFFFFFFFF);

  // Viền
  static const borderSubtle = Color(0xFFEDF2EE);
  static const borderDefault = Color(0xFFE1E8E3);
  static const borderStrong = Color(0xFFC9D4CD);

  // Semantic (Soft ~12%, Border ~28% trên nền trắng)
  static const success = Color(
    0xFF15803D,
  ); // dùng cho chữ/icon trên nền trắng cần ≥4.5
  static const successSoft = Color(0xFFE3F4E9);
  static const successBorder = Color(0xFFBEE5CC);
  static const warning = Color(0xFFD97706);
  static const warningSoft = Color(0xFFFAEFE1);
  static const warningBorder = Color(0xFFF4D9B9);
  static const information = Color(0xFF2563EB);
  static const informationSoft = Color(0xFFE5ECFD);
  static const informationBorder = Color(0xFFC2D3F9);
  static const error = Color(0xFFDC2626);
  static const errorSoft = Color(0xFFFBE5E5);
  static const errorBorder = Color(0xFFF5C2C2);

  // Accent
  static const accentBlue = Color(0xFF2563EB);
  static const accentCyan = Color(0xFF0D9488);
  static const accentGreen = Color(0xFF16A34A);
  static const accentAmber = Color(0xFFD97706);
  static const accentOrange = Color(0xFFEA580C);
  static const accentViolet = Color(0xFF7C3AED);
  static const accentPink = Color(0xFFDB2777);

  // Dinh dưỡng (AI_Rules §11.2)
  static const nutritionCalories = textPrimary;
  static const nutritionProtein = accentCyan;
  static const nutritionCarbs = accentAmber;
  static const nutritionFat = accentBlue;
  static const nutritionFiber = accentGreen;
  static const nutritionWater = Color(0xFF0EA5E9);

  // Hero (chỉ 1 khối hero mỗi màn)
  static const heroStart = Color(0xFF092C22);
  static const heroMid = Color(0xFF0F5138);
  static const heroEnd = Color(0xFF157347);
  static const heroGradient = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [heroStart, heroMid, heroEnd],
  );
}
