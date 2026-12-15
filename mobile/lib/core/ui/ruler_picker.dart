import 'package:flutter/material.dart';

import '../format/number_format.dart';
import '../theme/app_colors.dart';

/// Thước kéo ngang chọn số (chiều cao theo 0,5 cm, cân nặng theo 0,1 kg). Kéo thước để đổi giá
/// trị; vạch giữa là giá trị đang chọn. Không dùng package ngoài.
class RulerPicker extends StatefulWidget {
  const RulerPicker({
    super.key,
    required this.min,
    required this.max,
    required this.step,
    required this.value,
    required this.unit,
    required this.onChanged,
    this.decimals = 1,
    this.majorEvery = 10,
  });

  final double min;
  final double max;
  final double step;
  final double value;
  final String unit;
  final ValueChanged<double> onChanged;
  final int decimals;

  /// Cứ [majorEvery] vạch thì có một vạch dài kèm nhãn.
  final int majorEvery;

  @override
  State<RulerPicker> createState() => _RulerPickerState();
}

class _RulerPickerState extends State<RulerPicker> {
  static const _tick = 10.0;
  late final ScrollController _controller;
  late double _value = _clamp(widget.value);

  int get _count => ((widget.max - widget.min) / widget.step).round();

  double _clamp(double v) => v.clamp(widget.min, widget.max).toDouble();

  double _valueAt(double offset) {
    final i = (offset / _tick).round().clamp(0, _count);
    // Làm tròn theo số chữ số lẻ của step để không lộ sai số dấu phẩy động.
    return double.parse((widget.min + i * widget.step).toStringAsFixed(2));
  }

  @override
  void initState() {
    super.initState();
    _controller = ScrollController(
      initialScrollOffset:
          ((_value - widget.min) / widget.step).round() * _tick,
    );
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  bool _onScroll(ScrollNotification n) {
    final v = _valueAt(n.metrics.pixels);
    if (v != _value) {
      setState(() => _value = v);
      widget.onChanged(v);
    }
    return false;
  }

  @override
  Widget build(BuildContext context) {
    final text = Theme.of(context).textTheme;
    return Semantics(
      label: 'Thước chọn ${widget.unit}, đang chọn ${formatVi(_value, decimals: widget.decimals)}',
      child: Column(
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            crossAxisAlignment: CrossAxisAlignment.baseline,
            textBaseline: TextBaseline.alphabetic,
            children: [
              Text(
                formatVi(_value, decimals: widget.decimals),
                key: const Key('ruler-value'),
                style: text.displaySmall?.copyWith(
                  fontWeight: FontWeight.w800,
                  color: AppColors.primaryPressed,
                ),
              ),
              const SizedBox(width: 6),
              Text(widget.unit, style: text.titleMedium),
            ],
          ),
          const SizedBox(height: 12),
          SizedBox(
            height: 86,
            child: LayoutBuilder(
              builder: (context, c) {
                final half = c.maxWidth / 2;
                return Stack(
                  alignment: Alignment.topCenter,
                  children: [
                    NotificationListener<ScrollNotification>(
                      onNotification: _onScroll,
                      child: SingleChildScrollView(
                        key: const Key('ruler-scroll'),
                        controller: _controller,
                        scrollDirection: Axis.horizontal,
                        physics: const _SnapPhysics(_tick),
                        child: CustomPaint(
                          size: Size(_count * _tick + c.maxWidth, 86),
                          painter: _RulerPainter(
                            min: widget.min,
                            step: widget.step,
                            count: _count,
                            pad: half,
                            majorEvery: widget.majorEvery,
                            decimals: widget.decimals,
                            tickColor: AppColors.borderStrong,
                            majorColor: AppColors.textSecondary,
                            labelStyle: (text.bodySmall ?? const TextStyle())
                                .copyWith(color: AppColors.textTertiary),
                          ),
                        ),
                      ),
                    ),
                    IgnorePointer(
                      child: Container(
                        width: 3,
                        height: 56,
                        decoration: BoxDecoration(
                          color: AppColors.primary,
                          borderRadius: BorderRadius.circular(2),
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}

/// Dừng cuộn đúng vạch gần nhất.
class _SnapPhysics extends ScrollPhysics {
  const _SnapPhysics(this.tick, {super.parent});

  final double tick;

  @override
  _SnapPhysics applyTo(ScrollPhysics? ancestor) =>
      _SnapPhysics(tick, parent: buildParent(ancestor));

  @override
  Simulation? createBallisticSimulation(
    ScrollMetrics position,
    double velocity,
  ) {
    final sim = super.createBallisticSimulation(position, velocity);
    final target = sim == null ? position.pixels : sim.x(double.infinity);
    final snapped = ((target / tick).round() * tick).clamp(
      position.minScrollExtent,
      position.maxScrollExtent,
    );
    if ((snapped - position.pixels).abs() < 0.5) return null;
    return ScrollSpringSimulation(
      spring,
      position.pixels,
      snapped,
      velocity,
      tolerance: toleranceFor(position),
    );
  }
}

class _RulerPainter extends CustomPainter {
  _RulerPainter({
    required this.min,
    required this.step,
    required this.count,
    required this.pad,
    required this.majorEvery,
    required this.decimals,
    required this.tickColor,
    required this.majorColor,
    required this.labelStyle,
  });

  final double min;
  final double step;
  final int count;
  final double pad;
  final int majorEvery;
  final int decimals;
  final Color tickColor;
  final Color majorColor;
  final TextStyle labelStyle;

  @override
  void paint(Canvas canvas, Size size) {
    for (var i = 0; i <= count; i++) {
      final x = pad + i * _RulerPickerState._tick;
      final major = i % majorEvery == 0;
      final paint = Paint()
        ..color = major ? majorColor : tickColor
        ..strokeWidth = major ? 2 : 1;
      canvas.drawLine(Offset(x, 0), Offset(x, major ? 34 : 20), paint);
      if (major) {
        final label = TextPainter(
          text: TextSpan(
            text: formatVi(min + i * step, decimals: 0),
            style: labelStyle,
          ),
          textDirection: TextDirection.ltr,
        )..layout();
        label.paint(canvas, Offset(x - label.width / 2, 42));
      }
    }
  }

  @override
  bool shouldRepaint(_RulerPainter old) =>
      old.min != min || old.step != step || old.count != count || old.pad != pad;
}
