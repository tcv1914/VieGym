import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../data/exercise_models.dart';

/// Minh họa nhóm cơ (AI_Rules §35.3) vẽ bằng CustomPainter, thay media bài tập.
/// Hai hình mặt trước / mặt sau; cơ chính tô [AppColors.primary], cơ phụ tô
/// [AppColors.primaryBorder], cơ không tác động giữ tông trung tính.
class MuscleBodyMap extends StatelessWidget {
  const MuscleBodyMap({
    super.key,
    required this.primary,
    this.secondary = const {},
  });

  /// Từ danh sách nhóm cơ của bài.
  factory MuscleBodyMap.fromMuscles(List<ExerciseMuscle> muscles, {Key? key}) {
    final primary = {
      for (final m in muscles)
        if (m.isPrimary) m.code,
    };
    return MuscleBodyMap(
      key: key,
      primary: primary,
      secondary: {
        for (final m in muscles)
          if (!m.isPrimary && !primary.contains(m.code)) m.code,
      },
    );
  }

  /// Mã nhóm cơ (docs/49 §4.2).
  final Set<String> primary;
  final Set<String> secondary;

  /// Các mã có vùng vẽ (CARDIO là toàn thân, không có vùng riêng).
  static Iterable<String> get drawableCodes => _regions.keys;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final label = textTheme.labelMedium?.copyWith(
      color: AppColors.textTertiary,
    );
    return Semantics(
      label: 'Hình minh họa nhóm cơ',
      child: Column(
        children: [
          ConstrainedBox(
            constraints: const BoxConstraints(maxHeight: 260, maxWidth: 300),
            child: AspectRatio(
              aspectRatio: (_figureW * 2 + _gap) / _figureH,
              child: CustomPaint(
                painter: MuscleMapPainter(
                  primary: primary,
                  secondary: secondary,
                ),
              ),
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 300),
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    'Mặt trước',
                    textAlign: TextAlign.center,
                    style: label,
                  ),
                ),
                Expanded(
                  child: Text(
                    'Mặt sau',
                    textAlign: TextAlign.center,
                    style: label,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

const double _figureW = 120;
const double _figureH = 260;
const double _gap = 16;

class _Region {
  const _Region(this.front, this.rect, {this.oval = false, this.radius = 6});

  final bool front;
  final Rect rect;
  final bool oval;
  final double radius;

  /// Bản đối xứng qua trục giữa thân.
  _Region get mirrored => _Region(
    front,
    Rect.fromLTRB(
      _figureW - rect.right,
      rect.top,
      _figureW - rect.left,
      rect.bottom,
    ),
    oval: oval,
    radius: radius,
  );
}

List<_Region> _pair(
  bool front,
  Rect left, {
  bool oval = false,
  double radius = 6,
}) {
  final r = _Region(front, left, oval: oval, radius: radius);
  return [r, r.mirrored];
}

/// Vùng của từng mã trên khung 120×260 (mặt trước: front = true).
final Map<String, List<_Region>> _regions = {
  'CHEST': _pair(true, const Rect.fromLTRB(36, 54, 59, 78), radius: 8),
  'FRONT_DELTS': _pair(true, const Rect.fromLTRB(24, 48, 40, 64), oval: true),
  'SIDE_DELTS': [
    ..._pair(true, const Rect.fromLTRB(18, 52, 27, 70), oval: true),
    ..._pair(false, const Rect.fromLTRB(18, 52, 27, 70), oval: true),
  ],
  'BICEPS': _pair(true, const Rect.fromLTRB(16, 70, 29, 106)),
  'FOREARMS': [
    ..._pair(true, const Rect.fromLTRB(11, 116, 25, 156)),
    ..._pair(false, const Rect.fromLTRB(11, 116, 25, 156)),
  ],
  'ABS': [const _Region(true, Rect.fromLTRB(50, 82, 70, 132), radius: 6)],
  'OBLIQUES': _pair(true, const Rect.fromLTRB(38, 86, 47, 130)),
  'QUADRICEPS': _pair(true, const Rect.fromLTRB(38, 162, 56, 210), radius: 9),
  'ADDUCTORS': _pair(true, const Rect.fromLTRB(56, 160, 59.5, 196), radius: 2),
  'ABDUCTORS': [
    ..._pair(true, const Rect.fromLTRB(32, 142, 38, 174), radius: 3),
    ..._pair(false, const Rect.fromLTRB(32, 140, 38, 166), radius: 3),
  ],
  'TRAPS': [const _Region(false, Rect.fromLTRB(44, 42, 76, 62), radius: 10)],
  'REAR_DELTS': _pair(false, const Rect.fromLTRB(24, 48, 40, 64), oval: true),
  'UPPER_BACK': [
    const _Region(false, Rect.fromLTRB(48, 63, 72, 94), radius: 6),
  ],
  'LATS': _pair(false, const Rect.fromLTRB(34, 66, 47, 114), radius: 8),
  'LOWER_BACK': [
    const _Region(false, Rect.fromLTRB(48, 108, 72, 134), radius: 6),
  ],
  'TRICEPS': _pair(false, const Rect.fromLTRB(16, 70, 29, 106)),
  'GLUTES': _pair(false, const Rect.fromLTRB(39, 138, 59, 164), oval: true),
  'HAMSTRINGS': _pair(false, const Rect.fromLTRB(38, 166, 57, 212), radius: 9),
  'CALVES': [
    ..._pair(false, const Rect.fromLTRB(40, 218, 56, 250), radius: 8),
    ..._pair(true, const Rect.fromLTRB(42, 222, 54, 250), radius: 6),
  ],
};

/// Khung cơ thể đơn giản (đầu, thân, tay, chân) trên khung 120×260.
final List<RRect> _silhouette = [
  RRect.fromRectAndRadius(
    const Rect.fromLTRB(46, 6, 74, 38),
    const Radius.circular(14),
  ),
  RRect.fromRectAndRadius(
    const Rect.fromLTRB(53, 34, 67, 48),
    const Radius.circular(4),
  ),
  RRect.fromRectAndRadius(
    const Rect.fromLTRB(30, 44, 90, 142),
    const Radius.circular(16),
  ),
  RRect.fromRectAndRadius(
    const Rect.fromLTRB(34, 132, 86, 166),
    const Radius.circular(12),
  ),
  for (final left in const [
    Rect.fromLTRB(14, 50, 31, 112), // cánh tay trên
    Rect.fromLTRB(9, 110, 27, 160), // cẳng tay
    Rect.fromLTRB(10, 158, 26, 174), // bàn tay
    Rect.fromLTRB(36, 156, 59, 216), // đùi
    Rect.fromLTRB(38, 212, 57, 254), // cẳng chân
  ]) ...[
    RRect.fromRectAndRadius(left, const Radius.circular(9)),
    RRect.fromRectAndRadius(
      Rect.fromLTRB(
        _figureW - left.right,
        left.top,
        _figureW - left.left,
        left.bottom,
      ),
      const Radius.circular(9),
    ),
  ],
];

class MuscleMapPainter extends CustomPainter {
  MuscleMapPainter({required this.primary, required this.secondary});

  final Set<String> primary;
  final Set<String> secondary;

  @override
  void paint(Canvas canvas, Size size) {
    final scale = size.height / _figureH;
    final body = Paint()..color = AppColors.borderDefault;
    final inactive = Paint()..color = AppColors.borderStrong;
    final primaryPaint = Paint()..color = AppColors.primary;
    final secondaryPaint = Paint()..color = AppColors.primaryBorder;

    for (final front in const [true, false]) {
      canvas.save();
      canvas.scale(scale);
      if (!front) canvas.translate(_figureW + _gap, 0);
      for (final part in _silhouette) {
        canvas.drawRRect(part, body);
      }
      // Vẽ cơ không tác động trước, cơ phụ rồi cơ chính sau cùng để luôn nằm trên.
      for (final pass in const [0, 1, 2]) {
        for (final entry in _regions.entries) {
          final isPrimary = primary.contains(entry.key);
          final isSecondary = !isPrimary && secondary.contains(entry.key);
          final level = isPrimary ? 2 : (isSecondary ? 1 : 0);
          if (level != pass) continue;
          final paint = switch (level) {
            2 => primaryPaint,
            1 => secondaryPaint,
            _ => inactive,
          };
          for (final r in entry.value) {
            if (r.front != front) continue;
            if (r.oval) {
              canvas.drawOval(r.rect, paint);
            } else {
              canvas.drawRRect(
                RRect.fromRectAndRadius(r.rect, Radius.circular(r.radius)),
                paint,
              );
            }
          }
        }
      }
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(MuscleMapPainter old) =>
      !_sameSet(old.primary, primary) || !_sameSet(old.secondary, secondary);

  static bool _sameSet(Set<String> a, Set<String> b) =>
      a.length == b.length && a.containsAll(b);
}

/// Chú thích kèm tên nhóm cơ (không dùng màu làm cách phân biệt duy nhất).
class MuscleLegend extends StatelessWidget {
  const MuscleLegend({
    super.key,
    required this.primary,
    required this.secondary,
  });

  final List<ExerciseMuscle> primary;
  final List<ExerciseMuscle> secondary;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (primary.isNotEmpty)
          _LegendRow(
            color: AppColors.primary,
            title: 'Cơ chính',
            names: primary.map((m) => m.name).join(', '),
          ),
        if (secondary.isNotEmpty) ...[
          if (primary.isNotEmpty) const SizedBox(height: AppSpacing.sm),
          _LegendRow(
            color: AppColors.primaryBorder,
            title: 'Cơ phụ',
            names: secondary.map((m) => m.name).join(', '),
          ),
        ],
      ],
    );
  }
}

class _LegendRow extends StatelessWidget {
  const _LegendRow({
    required this.color,
    required this.title,
    required this.names,
  });

  final Color color;
  final String title;
  final String names;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Container(
          width: 12,
          height: 12,
          margin: const EdgeInsets.only(top: 3),
          decoration: BoxDecoration(
            color: color,
            borderRadius: BorderRadius.circular(3),
          ),
        ),
        const SizedBox(width: AppSpacing.sm),
        Expanded(
          child: Text.rich(
            TextSpan(
              children: [
                TextSpan(text: '$title: ', style: textTheme.labelLarge),
                TextSpan(
                  text: names,
                  style: textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
