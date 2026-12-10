import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/number_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/application/exercise_list_controller.dart';
import '../../../exercise/presentation/exercise_info.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../workout_widgets.dart';
import '../application/log_draft.dart';
import '../data/log_models.dart';
import 'log_format.dart';

/// "3 hiệp × 10 lần · 20 kg" / "· 20 kg (lần trước)" / "· tự chọn" (docs/47 B4).
String runPlanText(DraftLogExercise e) {
  final w = e.plannedWeight;
  final weight = switch (e.weightSource) {
    WeightSource.target => '${kgText(w!)} kg',
    WeightSource.last => '${kgText(w!)} kg (lần trước)',
    WeightSource.none => 'tự chọn',
  };
  return '${e.targetSets} hiệp × ${e.targetReps} lần · $weight';
}

/// Chi tiết một bài trong lúc tập (docs/47 B4): hướng dẫn động tác + bảng hiệp điền sẵn.
/// "Hoàn thành bài" pop danh sách hiệp đã sửa; quay lại không lưu thay đổi.
class ExerciseRunPage extends ConsumerStatefulWidget {
  const ExerciseRunPage({super.key, required this.exercise});

  final DraftLogExercise exercise;

  @override
  ConsumerState<ExerciseRunPage> createState() => _ExerciseRunPageState();
}

class _ExerciseRunPageState extends ConsumerState<ExerciseRunPage> {
  late final List<DraftSet> _sets;
  final _controllers = <int, TextEditingController>{};
  Map<String, String> _errors = {};
  bool _dirty = false;

  DraftLogExercise get _e => widget.exercise;

  @override
  void initState() {
    super.initState();
    final source = _e.sets.isEmpty ? _e.plannedSets() : _e.sets;
    _sets = [for (final s in source) DraftSet(reps: s.reps, weight: s.weight)];
  }

  @override
  void dispose() {
    for (final c in _controllers.values) {
      c.dispose();
    }
    super.dispose();
  }

  TextEditingController _controller(int key, String initial) =>
      _controllers.putIfAbsent(key, () => TextEditingController(text: initial));

  void _addSet() {
    if (_sets.length >= LogLimits.maxSets) return;
    final last = _sets.isEmpty ? null : _sets.last;
    setState(() {
      _sets.add(
        DraftSet(
          reps: last?.reps ?? (_e.targetReps?.toString() ?? ''),
          weight: last?.weight ?? '',
        ),
      );
      _errors = {};
      _dirty = true;
    });
  }

  void _removeSet(DraftSet s) {
    setState(() {
      _sets.remove(s);
      _controllers.remove(s.key * 2)?.dispose();
      _controllers.remove(s.key * 2 + 1)?.dispose();
      _errors = {};
      _dirty = true;
    });
  }

  Map<String, String> _validate() {
    final errors = <String, String>{};
    for (final s in _sets) {
      final reps = int.tryParse(s.reps.trim());
      if (s.reps.trim().isEmpty) {
        errors['${s.key}.reps'] = 'Nhập số lần';
      } else if (reps == null ||
          reps < LogLimits.repsMin ||
          reps > LogLimits.repsMax) {
        errors['${s.key}.reps'] =
            'Số lần nguyên từ ${LogLimits.repsMin} đến ${LogLimits.repsMax}';
      }
      if (s.weight.trim().isEmpty) {
        errors['${s.key}.kg'] = 'Nhập kg (0 nếu không tạ)';
      } else if (parseViDecimal(s.weight, maxDecimals: 2) == null) {
        errors['${s.key}.kg'] = '0–999,99, tối đa 2 số lẻ';
      }
    }
    return errors;
  }

  void _complete() {
    final errors = _validate();
    setState(() => _errors = errors);
    if (errors.isNotEmpty) {
      showSnack(context, 'Kiểm tra lại các ô báo đỏ');
      return;
    }
    _dirty = false;
    Navigator.of(context).pop([
      for (final s in _sets)
        DraftSet(reps: s.reps.trim(), weight: s.weight.trim()),
    ]);
  }

  Future<bool> _confirmLeave() async {
    final leave = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Bỏ số vừa sửa?'),
        content: const Text(
          'Bấm "Hoàn thành bài" để lưu số hiệp vào buổi tập.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Ở lại'),
          ),
          TextButton(
            key: const Key('run-discard'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Bỏ'),
          ),
        ],
      ),
    );
    return leave == true;
  }

  @override
  Widget build(BuildContext context) {
    final detail = ref.watch(exerciseDetailProvider(_e.exerciseId));
    final filters = ref.watch(exerciseFiltersProvider).value;
    final scheme = Theme.of(context).colorScheme;
    final data = detail.value;

    return PopScope(
      canPop: !_dirty,
      onPopInvokedWithResult: (didPop, _) async {
        if (didPop) return;
        final navigator = Navigator.of(context);
        if (await _confirmLeave() && mounted) {
          _dirty = false;
          navigator.pop();
        }
      },
      child: GymScaffold(
        appBar: GymAppBar(eyebrow: 'THỰC HIỆN BÀI', title: _e.name),
        bottomNavigationBar: SafeArea(
          minimum: const EdgeInsets.fromLTRB(16, 8, 16, 12),
          child: BusyButton(
            key: const Key('run-complete'),
            busy: false,
            onPressed: _complete,
            label: 'Hoàn thành bài',
          ),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
          children: [
            if (data != null)
              ExerciseOverviewCard(detail: data, filters: filters)
            else
              GymCard(
                padding: const EdgeInsets.all(14),
                child: Row(
                  children: [
                    ExerciseThumbnail(url: _e.thumbnailUrl, size: 56),
                    const SizedBox(width: 12),
                    Expanded(
                      child: detail.hasError
                          ? Text(
                              'Không tải được hướng dẫn động tác.',
                              style: TextStyle(color: scheme.error),
                            )
                          : const LinearProgressIndicator(),
                    ),
                    if (detail.hasError)
                      TextButton(
                        onPressed: () => ref.invalidate(
                          exerciseDetailProvider(_e.exerciseId),
                        ),
                        child: const Text('Thử lại'),
                      ),
                  ],
                ),
              ),
            const SizedBox(height: 14),
            _setsCard(),
            if (data != null) ...[
              const SizedBox(height: 14),
              ExerciseStepsCard(steps: data.steps),
              if (data.commonMistakes.isNotEmpty) ...[
                const SizedBox(height: 14),
                ExerciseMistakesCard(mistakes: data.commonMistakes),
              ],
            ],
          ],
        ),
      ),
    );
  }

  Widget _setsCard() {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final rest = _e.restSeconds;
    return GymCard(
      padding: const EdgeInsets.fromLTRB(12, 14, 8, 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(left: 4),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Kế hoạch: ${runPlanText(_e)}',
                  key: const Key('run-plan'),
                  style: const TextStyle(
                    fontWeight: FontWeight.w800,
                    color: GymColors.heroMid,
                  ),
                ),
                if (rest != null) ...[
                  const SizedBox(height: 4),
                  Text(
                    'Nghỉ gợi ý $rest giây giữa các hiệp',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: scheme.onSurfaceVariant,
                    ),
                  ),
                ],
                if (_e.weightSource == WeightSource.none) ...[
                  const SizedBox(height: 4),
                  Text(
                    'Chưa có mức tạ: nhập mức tạ bạn dùng (0 nếu không dùng tạ).',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: scheme.onSurfaceVariant,
                    ),
                  ),
                ],
              ],
            ),
          ),
          for (var j = 0; j < _sets.length; j++) _setRow(_sets[j], j),
          const SizedBox(height: 8),
          TextButton.icon(
            key: const Key('run-add-set'),
            onPressed: _sets.length >= LogLimits.maxSets ? null : _addSet,
            icon: const Icon(Icons.add_rounded, size: 18),
            label: const Text('Thêm hiệp'),
          ),
        ],
      ),
    );
  }

  Widget _setRow(DraftSet s, int j) {
    InputDecoration deco(String label, String? error) =>
        gymInputDecoration(context, labelText: label).copyWith(
          isDense: true,
          contentPadding: const EdgeInsets.symmetric(
            horizontal: 12,
            vertical: 12,
          ),
          errorText: error,
          errorMaxLines: 2,
        );
    return Padding(
      key: ValueKey('run-set-${s.key}'),
      padding: const EdgeInsets.only(top: 10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 58,
            margin: const EdgeInsets.only(top: 8, right: 8),
            padding: const EdgeInsets.symmetric(vertical: 6),
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: GymColors.vibrantGreen.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(10),
            ),
            child: Text(
              'Hiệp ${j + 1}',
              style: const TextStyle(
                fontWeight: FontWeight.w800,
                fontSize: 12,
                color: GymColors.heroMid,
              ),
            ),
          ),
          Expanded(
            child: TextField(
              key: Key('run-reps-$j'),
              controller: _controller(s.key * 2, s.reps),
              keyboardType: TextInputType.number,
              onChanged: (v) {
                s.reps = v;
                if (!_dirty) setState(() => _dirty = true);
              },
              decoration: deco('Số lần', _errors['${s.key}.reps']),
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: TextField(
              key: Key('run-kg-$j'),
              controller: _controller(s.key * 2 + 1, s.weight),
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              onChanged: (v) {
                s.weight = v;
                if (!_dirty) setState(() => _dirty = true);
              },
              decoration: deco('Tạ (kg)', _errors['${s.key}.kg']),
            ),
          ),
          IconButton(
            key: Key('run-remove-set-$j'),
            tooltip: 'Xóa hiệp',
            onPressed: _sets.length <= 1 ? null : () => _removeSet(s),
            icon: const Icon(Icons.remove_circle_outline_rounded),
          ),
        ],
      ),
    );
  }
}
