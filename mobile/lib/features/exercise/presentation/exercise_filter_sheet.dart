import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/gym_ui.dart';
import '../data/catalog_models.dart';
import '../data/exercise_models.dart';

/// Chọn tối đa một giá trị mỗi nhóm (nhóm cơ, thiết bị, độ khó). Trả truy vấn mới khi bấm
/// Áp dụng, null khi đóng.
Future<ExerciseQuery?> showExerciseFilterSheet(
  BuildContext context, {
  required List<MuscleGroup> muscleGroups,
  required List<Equipment> equipment,
  required ExerciseQuery current,
}) => showModalBottomSheet<ExerciseQuery>(
  context: context,
  isScrollControlled: true,
  showDragHandle: true,
  builder: (_) => _FilterSheet(
    muscleGroups: muscleGroups,
    equipment: equipment,
    current: current,
  ),
);

typedef _Option = (String id, String label);

class _FilterSheet extends StatefulWidget {
  const _FilterSheet({
    required this.muscleGroups,
    required this.equipment,
    required this.current,
  });

  final List<MuscleGroup> muscleGroups;
  final List<Equipment> equipment;
  final ExerciseQuery current;

  @override
  State<_FilterSheet> createState() => _FilterSheetState();
}

class _FilterSheetState extends State<_FilterSheet> {
  late String? _muscleGroup = widget.current.muscleGroupId;
  late String? _equipment = widget.current.equipmentId;
  late String? _difficulty = widget.current.difficulty;

  int get _selectedCount =>
      [_muscleGroup, _equipment, _difficulty].where((v) => v != null).length;

  Widget _group(
    String title,
    IconData icon,
    String keyPrefix,
    List<_Option> options,
    String? selected,
    ValueChanged<String?> onChanged,
  ) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(icon, size: 17, color: AppColors.textSecondary),
              const SizedBox(width: 6),
              Text(
                title,
                style: Theme.of(context).textTheme.titleSmall
                    ?.copyWith(fontWeight: FontWeight.w800),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final (id, label) in options)
                ChoiceChip(
                  key: Key('$keyPrefix-$id'),
                  label: Text(label),
                  selected: selected == id,
                  // Bấm lại chip đang chọn để bỏ lọc nhóm đó.
                  onSelected: (on) => setState(() => onChanged(on ? id : null)),
                ),
            ],
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            GymSectionHeader(
              icon: Icons.tune_rounded,
              title: 'Bộ lọc bài tập',
              trailing: _selectedCount > 0
                  ? GymPill(label: 'Đang chọn $_selectedCount')
                  : null,
            ),
            const SizedBox(height: 18),
            _group(
              'Nhóm cơ',
              Icons.accessibility_new_rounded,
              'filter-muscle',
              [for (final m in widget.muscleGroups) (m.id, m.name)],
              _muscleGroup,
              (v) => _muscleGroup = v,
            ),
            _group(
              'Thiết bị',
              Icons.fitness_center_rounded,
              'filter-equipment',
              [for (final e in widget.equipment) (e.id, e.name)],
              _equipment,
              (v) => _equipment = v,
            ),
            _group(
              'Độ khó',
              Icons.speed_rounded,
              'filter-difficulty',
              [for (final d in difficultyCodes) (d, difficultyLabel(d))],
              _difficulty,
              (v) => _difficulty = v,
            ),
            const SizedBox(height: 4),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton(
                    key: const Key('filter-clear'),
                    onPressed: () => setState(() {
                      _muscleGroup = null;
                      _equipment = null;
                      _difficulty = null;
                    }),
                    child: const Text('Xóa lọc'),
                  ),
                ),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: FilledButton(
                    key: const Key('filter-apply'),
                    onPressed: () => Navigator.of(context).pop(
                      widget.current.withFilters(
                        muscleGroupId: _muscleGroup,
                        equipmentId: _equipment,
                        difficulty: _difficulty,
                      ),
                    ),
                    child: const Text('Áp dụng'),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
