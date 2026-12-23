import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/workout_widgets.dart';
import '../data/health_api.dart';

/// Gợi ý nhanh; AI thực đơn loại món có tên chứa các từ này ("Hải sản" loại cả tôm, cua, ốc...).
const commonAvoidFoods = [
  'Hải sản',
  'Tôm',
  'Cua',
  'Thịt bò',
  'Thịt heo',
  'Thịt gà',
  'Trứng',
  'Sữa',
  'Đậu phộng',
  'Nấm',
];

const _maxItems = 50;
const _maxLength = 100;

/// Danh sách món không ăn được: chip gợi ý + ô tự nhập. Không giữ state, đổi qua [onChanged].
class FoodAvoidPicker extends StatefulWidget {
  const FoodAvoidPicker({
    super.key,
    required this.foods,
    required this.onChanged,
    this.enabled = true,
  });

  final List<String> foods;
  final ValueChanged<List<String>> onChanged;
  final bool enabled;

  @override
  State<FoodAvoidPicker> createState() => _FoodAvoidPickerState();
}

class _FoodAvoidPickerState extends State<FoodAvoidPicker> {
  final _input = TextEditingController();

  @override
  void dispose() {
    _input.dispose();
    super.dispose();
  }

  bool _has(String name) =>
      widget.foods.any((f) => f.toLowerCase() == name.toLowerCase());

  void _toggle(String name) {
    final next = _has(name)
        ? widget.foods.where((f) => f.toLowerCase() != name.toLowerCase()).toList()
        : [...widget.foods, name];
    widget.onChanged(next);
  }

  void _add() {
    final names = _input.text
        .split(RegExp(r'[,;\n]'))
        .map((e) => e.trim().replaceAll(RegExp(r'\s+'), ' '))
        .where((e) => e.isNotEmpty && e.length <= _maxLength);
    final next = [...widget.foods];
    for (final n in names) {
      if (next.length >= _maxItems) break;
      if (!next.any((f) => f.toLowerCase() == n.toLowerCase())) next.add(n);
    }
    _input.clear();
    widget.onChanged(next);
  }

  @override
  Widget build(BuildContext context) {
    final custom = widget.foods
        .where((f) => !commonAvoidFoods.any((c) => c.toLowerCase() == f.toLowerCase()))
        .toList();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final name in commonAvoidFoods)
              FilterChip(
                key: Key('avoid-$name'),
                label: Text(name),
                selected: _has(name),
                selectedColor: AppColors.primarySurface,
                onSelected: widget.enabled ? (_) => _toggle(name) : null,
              ),
            for (final name in custom)
              InputChip(
                key: Key('avoid-custom-$name'),
                label: Text(name),
                selected: true,
                selectedColor: AppColors.primarySurface,
                onDeleted: widget.enabled ? () => _toggle(name) : null,
                onPressed: null,
              ),
          ],
        ),
        const SizedBox(height: 16),
        Row(
          children: [
            Expanded(
              child: TextField(
                key: const Key('avoid-input'),
                controller: _input,
                enabled: widget.enabled,
                maxLength: _maxLength,
                textInputAction: TextInputAction.done,
                onSubmitted: (_) => _add(),
                decoration: const InputDecoration(
                  hintText: 'Món khác, ví dụ: sầu riêng, mắm tôm',
                  counterText: '',
                ),
              ),
            ),
            const SizedBox(width: 8),
            IconButton.filledTonal(
              key: const Key('avoid-add'),
              onPressed: widget.enabled ? _add : null,
              icon: const Icon(Icons.add_rounded),
              tooltip: 'Thêm',
            ),
          ],
        ),
      ],
    );
  }
}

/// Màn sửa trong tab Cá nhân.
class FoodAvoidPage extends ConsumerStatefulWidget {
  const FoodAvoidPage({super.key});

  @override
  ConsumerState<FoodAvoidPage> createState() => _FoodAvoidPageState();
}

class _FoodAvoidPageState extends ConsumerState<FoodAvoidPage> {
  late Future<List<String>> _load = ref.read(healthApiProvider).fetchAvoidFoods();
  List<String>? _foods;
  bool _saving = false;

  Future<void> _save() async {
    setState(() => _saving = true);
    try {
      await ref.read(healthApiProvider).saveAvoidFoods(_foods!);
      if (!mounted) return;
      showSnack(context, 'Đã lưu. AI sẽ không gợi ý các món này.');
      Navigator.of(context).pop();
    } catch (e) {
      if (!mounted) return;
      setState(() => _saving = false);
      showSnack(context, friendlyError(e, fallback: 'Không lưu được, vui lòng thử lại.'));
    }
  }

  @override
  Widget build(BuildContext context) => GymScaffold(
    appBar: const GymAppBar(eyebrow: 'ĂN UỐNG', title: 'Món không ăn được'),
    body: FutureBuilder<List<String>>(
      future: _load,
      builder: (context, snap) {
        if (snap.hasError) {
          return GymStateView(
            icon: Icons.error_outline_rounded,
            message: friendlyError(snap.error!, fallback: 'Không tải được danh sách.'),
            action: FilledButton(
              onPressed: () => setState(() {
                _load = ref.read(healthApiProvider).fetchAvoidFoods();
              }),
              child: const Text('Thử lại'),
            ),
          );
        }
        if (!snap.hasData) return const Center(child: CircularProgressIndicator());
        final foods = _foods ??= [...snap.data!];
        return ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
          children: [
            const Text(
              'Dị ứng, kiêng hoặc không thích. AI gợi ý thực đơn sẽ bỏ các món có tên chứa những từ này.',
            ),
            const SizedBox(height: 16),
            FoodAvoidPicker(
              foods: foods,
              enabled: !_saving,
              onChanged: (v) => setState(() => _foods = v),
            ),
            const SizedBox(height: 24),
            BusyButton(
              key: const Key('avoid-save'),
              busy: _saving,
              onPressed: _save,
              label: 'Lưu',
            ),
          ],
        );
      },
    ),
  );
}
