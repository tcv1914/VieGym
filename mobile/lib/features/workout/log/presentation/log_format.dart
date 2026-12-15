import '../../../../core/format/number_format.dart';
import '../data/log_models.dart';

/// 20 → "20", 22.5 → "22,5", 12.25 → "12,25".
String kgText(double kg) {
  if (kg == kg.roundToDouble()) return formatVi(kg, decimals: 0);
  final two = formatVi(kg, decimals: 2);
  return two.endsWith('0') ? two.substring(0, two.length - 1) : two;
}

/// "15/16 hiệp · 5.400 kg"
String totalsText(LogSummary s) =>
    '${s.completedSets}/${s.plannedSets} hiệp · ${formatVi(s.totalVolumeKg, decimals: 0)} kg';

/// 3120 → "52 phút"; 3720 → "1 giờ 2 phút"; dưới 1 phút → "<1 phút".
String durationText(int seconds) {
  if (seconds < 60) return '<1 phút';
  final h = seconds ~/ 3600;
  final m = (seconds % 3600) ~/ 60;
  return h > 0 ? '$h giờ $m phút' : '$m phút';
}

/// 83 → "01:23"; 3725 → "1:02:05".
String clockText(int seconds) {
  final s = seconds < 0 ? 0 : seconds;
  final h = s ~/ 3600;
  final m = (s % 3600) ~/ 60;
  final sec = s % 60;
  String two(int n) => n.toString().padLeft(2, '0');
  return h > 0 ? '$h:${two(m)}:${two(sec)}' : '${two(m)}:${two(sec)}';
}
