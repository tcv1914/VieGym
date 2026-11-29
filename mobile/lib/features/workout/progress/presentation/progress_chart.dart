import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../data/progress_models.dart';

/// Biểu đồ tiến bộ theo bài: mỗi buổi tập là một chấm, trục X theo khoảng cách ngày thật giữa
/// [from] và [to]. Buổi không có giá trị cho chỉ số (vd. không có hiệp ≤ 12 lần để ước 1RM)
/// thì không có chấm, không nội suy. Vẽ tay bằng CustomPainter như `WeightChart`; chạm gần một
/// chấm gọi [onPointTap].
class ProgressChart extends StatelessWidget {
  const ProgressChart({
    super.key,
    required this.points,
    required this.metric,
    required this.from,
    required this.to,
    this.onPointTap,
  });

  final List<ProgressPoint> points;
  final ProgressMetric metric;
  final DateTime from;
  final DateTime to;
  final ValueChanged<ProgressPoint>? onPointTap;

  /// Bán kính vùng chạm quanh chấm.
  static const _hitRadius = 28.0;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final text = Theme.of(context).textTheme.bodySmall!;
    final shown = [
      for (final p in points)
        if (metric.valueOf(p) != null) p,
    ];
    return Semantics(
      label:
          'Biểu đồ ${metric.label} ${shown.length} buổi tập từ ${viDate(from)} đến ${viDate(to)}',
      child: SizedBox(
        height: 210,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final size = Size(constraints.maxWidth, 210);
            final layout = _ChartLayout(shown, metric, from, to, size);
            return GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTapUp: onPointTap == null
                  ? null
                  : (d) {
                      final hit = layout.nearest(d.localPosition, _hitRadius);
                      if (hit != null) onPointTap!(hit);
                    },
              child: CustomPaint(
                key: const Key('progress-canvas'),
                size: size,
                painter: _ProgressPainter(
                  layout: layout,
                  line: GymColors.vibrantGreen,
                  grid: scheme.outlineVariant.withValues(alpha: 0.65),
                  dotInner: scheme.surface,
                  textStyle: text.copyWith(
                    color: scheme.onSurfaceVariant,
                    fontWeight: FontWeight.w600,
                    fontSize: 11.5,
                  ),
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

/// Toạ độ các chấm; dùng chung cho vẽ và nhận chạm để hai bên luôn khớp nhau.
class _ChartLayout {
  _ChartLayout(this.shown, this.metric, this.from, this.to, this.size) {
    plot = Rect.fromLTRB(left, top, size.width - right, size.height - bottom);
    if (shown.isEmpty || plot.width <= 0 || plot.height <= 0) {
      minV = 0;
      maxV = 1;
      return;
    }
    final values = shown.map((p) => metric.valueOf(p)!);
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    // Biên tối thiểu để đường gần phẳng không bị phóng to thành dao động lớn.
    final pad = math.max(0.5, (hi - lo) * 0.15);
    lo = math.max(0, (lo - pad).floorToDouble());
    hi = (hi + pad).ceilToDouble();
    minV = lo;
    maxV = hi;
  }

  static const left = 48.0;
  static const bottom = 24.0;
  static const top = 10.0;
  static const right = 12.0;

  final List<ProgressPoint> shown;
  final ProgressMetric metric;
  final DateTime from;
  final DateTime to;
  final Size size;
  late final Rect plot;
  late final double minV;
  late final double maxV;

  double y(double v) => plot.bottom - plot.height * (v - minV) / (maxV - minV);

  Offset offsetOf(ProgressPoint p) {
    final spanDays = math.max(1, to.difference(from).inDays);
    final day = p.workoutDate.difference(from).inDays.clamp(0, spanDays);
    return Offset(
      plot.left + plot.width * day / spanDays,
      y(metric.valueOf(p)!),
    );
  }

  ProgressPoint? nearest(Offset tap, double radius) {
    ProgressPoint? best;
    var bestDist = radius;
    for (final p in shown) {
      final d = (offsetOf(p) - tap).distance;
      if (d <= bestDist) {
        best = p;
        bestDist = d;
      }
    }
    return best;
  }
}

class _ProgressPainter extends CustomPainter {
  _ProgressPainter({
    required this.layout,
    required this.line,
    required this.grid,
    required this.dotInner,
    required this.textStyle,
  });

  final _ChartLayout layout;
  final Color line;
  final Color grid;
  final Color dotInner;
  final TextStyle textStyle;

  @override
  void paint(Canvas canvas, Size size) {
    final plot = layout.plot;
    if (plot.width <= 0 || plot.height <= 0) return;

    final gridPaint = Paint()
      ..color = grid
      ..strokeWidth = 1;
    for (final v in [
      layout.minV,
      (layout.minV + layout.maxV) / 2,
      layout.maxV,
    ]) {
      final y = layout.y(v);
      canvas.drawLine(Offset(plot.left, y), Offset(plot.right, y), gridPaint);
      _label(
        canvas,
        formatViCompact(v, maxDecimals: 1),
        Offset(plot.left - 8, y),
        alignRight: true,
      );
    }
    _label(
      canvas,
      viDayMonth(layout.from),
      Offset(plot.left, plot.bottom + 13),
      alignLeft: true,
    );
    _label(
      canvas,
      viDayMonth(layout.to),
      Offset(plot.right, plot.bottom + 13),
      alignRight: true,
    );

    final points = [for (final p in layout.shown) layout.offsetOf(p)];

    if (points.length > 1) {
      final areaPath = Path()..moveTo(points.first.dx, plot.bottom);
      for (final p in points) {
        areaPath.lineTo(p.dx, p.dy);
      }
      areaPath
        ..lineTo(points.last.dx, plot.bottom)
        ..close();
      canvas.drawPath(
        areaPath,
        Paint()
          ..shader = LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [
              line.withValues(alpha: 0.24),
              line.withValues(alpha: 0.0),
            ],
          ).createShader(plot),
      );

      final path = Path()..moveTo(points.first.dx, points.first.dy);
      for (final p in points.skip(1)) {
        path.lineTo(p.dx, p.dy);
      }
      canvas.drawPath(
        path,
        Paint()
          ..color = line
          ..style = PaintingStyle.stroke
          ..strokeCap = StrokeCap.round
          ..strokeJoin = StrokeJoin.round
          ..strokeWidth = 2.8,
      );
    }

    final outerDot = Paint()..color = line;
    final innerDot = Paint()..color = dotInner;
    for (final p in points) {
      canvas.drawCircle(p, 5.0, outerDot);
      canvas.drawCircle(p, 2.3, innerDot);
    }
  }

  void _label(
    Canvas canvas,
    String text,
    Offset anchor, {
    bool alignRight = false,
    bool alignLeft = false,
  }) {
    final tp = TextPainter(
      text: TextSpan(text: text, style: textStyle),
      textDirection: TextDirection.ltr,
    )..layout();
    final dx = alignRight
        ? anchor.dx - tp.width
        : alignLeft
        ? anchor.dx
        : anchor.dx - tp.width / 2;
    tp.paint(canvas, Offset(dx, anchor.dy - tp.height / 2));
  }

  @override
  bool shouldRepaint(_ProgressPainter old) =>
      old.layout.shown != layout.shown ||
      old.layout.metric != layout.metric ||
      old.layout.from != layout.from ||
      old.layout.to != layout.to ||
      old.layout.size != layout.size ||
      old.line != line ||
      old.dotInner != dotInner;
}
