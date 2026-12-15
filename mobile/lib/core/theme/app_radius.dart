import 'package:flutter/painting.dart';

/// Bo góc (AI_Rules §16): card 18, filled button 16, elevated 14, input 14.
abstract final class AppRadius {
  static const double card = 18;
  static const double button = 16;
  static const double buttonSecondary = 14;
  static const double input = 14;
  static const double chip = 16;
  static const double sheet = 26;
  static const double dialog = 22;
  static const double pill = 20;

  static BorderRadius get cardBorder => BorderRadius.circular(card);
  static BorderRadius get buttonBorder => BorderRadius.circular(button);
  static BorderRadius get inputBorder => BorderRadius.circular(input);
}
