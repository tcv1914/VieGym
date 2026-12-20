import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'dart:async';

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
    _repeat?.cancel();
    _controller.dispose();
    super.dispose();
  }

  Timer? _repeat;

  void _setValue(double v) {
    final next = _clamp(double.parse(v.toStringAsFixed(2)));
    if (next == _value) return;
    setState(() => _value = next);
    widget.onChanged(next);
    if (_controller.hasClients) {
      _controller.jumpTo(((next - widget.min) / widget.step).round() * _tick);
    }
  }

  void _nudge(int dir) => _setValue(_value + dir * widget.step);

  void _startRepeat(int dir) {
    _repeat?.cancel();
    _repeat = Timer.periodic(
      const Duration(milliseconds: 90),
      (_) => _nudge(dir),
    );
  }

  void _stopRepeat() {
    _repeat?.cancel();
    _repeat = null;
  }

  Future<void> _editValue() async {
    final entered = await showDialog<double>(
      context: context,
      builder: (_) => _NumberDialog(
        initial: formatVi(_value, decimals: widget.decimals),
        min: widget.min,
        max: widget.max,
        unit: widget.unit,
      ),
    );
    if (entered == null || !mounted) return;
    // Làm tròn về vạch gần nhất của thước.
    final index = ((entered - widget.min) / widget.step).round();
    _setValue(widget.min + index * widget.step);
  }

  Widget _stepButton(IconData icon, String tooltip, int dir, Key key) =>
      Listener(
        onPointerUp: (_) => _stopRepeat(),
        onPointerCancel: (_) => _stopRepeat(),
        child: GestureDetector(
          onLongPressStart: (_) => _startRepeat(dir),
          onLongPressEnd: (_) => _stopRepeat(),
          child: IconButton.filledTonal(
            key: key,
            tooltip: tooltip,
            onPressed: () => _nudge(dir),
            icon: Icon(icon),
          ),
        ),
      );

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
    final shown = formatVi(_value, decimals: widget.decimals);
    return Semantics(
      label: 'Thước chọn ${widget.unit}',
      value: '$shown ${widget.unit}',
      increasedValue: formatVi(
        _clamp(_value + widget.step),
        decimals: widget.decimals,
      ),
      decreasedValue: formatVi(
        _clamp(_value - widget.step),
        decimals: widget.decimals,
      ),
      onIncrease: () => _nudge(1),
      onDecrease: () => _nudge(-1),
      child: Column(
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              _stepButton(
                Icons.remove_rounded,
                'Giảm',
                -1,
                const Key('ruler-minus'),
              ),
              const SizedBox(width: 8),
              InkWell(
                key: const Key('ruler-edit'),
                borderRadius: BorderRadius.circular(8),
                onTap: _editValue,
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 6),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.baseline,
                    textBaseline: TextBaseline.alphabetic,
                    children: [
                      Text(
                        shown,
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
                ),
              ),
              const SizedBox(width: 8),
              _stepButton(
                Icons.add_rounded,
                'Tăng',
                1,
                const Key('ruler-plus'),
              ),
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


/// Hộp nhập số tay; tự giữ và hủy controller để an toàn khi hộp đang đóng dần.
class _NumberDialog extends StatefulWidget {
  const _NumberDialog({
    required this.initial,
    required this.min,
    required this.max,
    required this.unit,
  });

  final String initial;
  final double min;
  final double max;
  final String unit;

  @override
  State<_NumberDialog> createState() => _NumberDialogState();
}

class _NumberDialogState extends State<_NumberDialog> {
  late final _controller = TextEditingController(text: widget.initial);
  String? _error;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _submit() {
    final v = double.tryParse(_controller.text.trim().replaceAll(',', '.'));
    if (v == null || v < widget.min || v > widget.max) {
      setState(
        () => _error =
            'Nhập số từ ${formatViCompact(widget.min)} đến ${formatViCompact(widget.max)} ${widget.unit}.',
      );
      return;
    }
    Navigator.of(context).pop(v);
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
    title: Text('Nhập số (${widget.unit})'),
    content: TextField(
      key: const Key('ruler-input'),
      controller: _controller,
      autofocus: true,
      keyboardType: const TextInputType.numberWithOptions(decimal: true),
      inputFormatters: [FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]'))],
      decoration: InputDecoration(suffixText: widget.unit, errorText: _error),
      onSubmitted: (_) => _submit(),
    ),
    actions: [
      TextButton(
        onPressed: () => Navigator.of(context).pop(),
        child: const Text('Hủy'),
      ),
      FilledButton(onPressed: _submit, child: const Text('Xong')),
    ],
  );
}
