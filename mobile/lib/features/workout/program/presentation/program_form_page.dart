import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/api_client.dart';
import '../../../../core/network/error_text.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/data/exercise_api.dart';
import '../../../exercise/data/exercise_models.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../workout_widgets.dart';
import '../application/program_draft.dart';
import '../application/program_providers.dart';
import '../data/program_api.dart';
import '../data/program_models.dart';
import 'exercise_picker_page.dart';

/// Tạo ([initial] null) hoặc sửa giáo án. Lưu cả cấu trúc một lần; pop trả về
/// [ProgramDetail] đã lưu. Bản nháp nằm trong State: lỗi mạng không mất dữ liệu.
class ProgramFormPage extends ConsumerStatefulWidget {
  const ProgramFormPage({super.key, this.initial, this.initialDraft});

  final ProgramDetail? initial;

  /// Bản nháp tạo mới điền sẵn (vd. AI gợi ý giáo án). Lưu vẫn là POST như tạo thường.
  final ProgramDraft? initialDraft;

  @override
  ConsumerState<ProgramFormPage> createState() => _ProgramFormPageState();
}

class _ProgramFormPageState extends ConsumerState<ProgramFormPage> {
  late final ProgramDraft _draft =
      widget.initialDraft ??
      (widget.initial == null
          ? (ProgramDraft()..addDay())
          : ProgramDraft.fromDetail(widget.initial!));
  Map<String, String> _errors = {};

  /// Bản nháp có sẵn chưa được lưu nên thoát phải hỏi xác nhận.
  late bool _dirty = widget.initialDraft != null;
  bool _saving = false;

  /// Thiết bị user đã chọn; null = chưa chọn lần nào hoặc không tải được → không cảnh báo thiếu thiết bị.
  Set<String>? _ownedEquipment;

  @override
  void initState() {
    super.initState();
    _loadEquipment();
  }

  Future<void> _loadEquipment() async {
    final api = ref.read(exerciseApiProvider);
    try {
      final prefs = await api.equipmentPreferences();
      if (!prefs.onboardingCompleted) return;
      // Tải song song, mỗi bài một lượt (không chờ tuần tự từng bài).
      await Future.wait([
        for (final day in _draft.days)
          for (final e in day.exercises)
            if (e.equipment == null && e.active && e.warning == null)
              api.detail(e.exerciseId).then((d) {
                e.equipment = d.summary.equipment;
              }).catchError((_) {
                // Không biết thiết bị của bài này thì không cảnh báo.
              }),
      ]);
      if (!mounted) return;
      setState(() => _ownedEquipment = prefs.selectedEquipmentIds);
    } catch (_) {
      // Không tải được lựa chọn thiết bị: bỏ qua cảnh báo thiếu thiết bị.
    }
  }

  /// Tên thiết bị bài cần mà user chưa chọn (BODYWEIGHT luôn có).
  List<String> _missingEquipment(DraftExercise e) {
    final owned = _ownedEquipment;
    if (owned == null || e.equipment == null) return const [];
    return [
      for (final q in e.equipment!)
        if (q.required && q.code != 'BODYWEIGHT' && !owned.contains(q.id)) q.name,
    ];
  }

  Future<void> _suggest(DraftDay day, int j) async {
    final e = day.exercises[j];
    final picked = await showModalBottomSheet<ExerciseSummary>(
      context: context,
      isScrollControlled: true,
      builder: (_) => _SubstituteSheet(
        exerciseId: e.exerciseId,
        taken: day.exercises.map((x) => x.exerciseId).toSet(),
      ),
    );
    if (picked == null || !mounted) return;
    _restructure(() => day.exercises[j] = e.replacedWith(picked));
  }

  void _changed([String? path]) {
    final clearError = path != null && _errors.containsKey(path);
    if (_dirty && !clearError) return;
    setState(() {
      _dirty = true;
      if (clearError) _errors = {..._errors}..remove(path);
    });
  }

  void _restructure(VoidCallback change) => setState(() {
    change();
    _dirty = true;
    _errors = {};
  });

  Future<void> _addExercise(DraftDay day) async {
    final picked = await Navigator.of(context).push<ExerciseSummary>(
      MaterialPageRoute(
        builder: (_) => ExercisePickerPage(
          alreadyInDay: day.exercises.map((e) => e.exerciseId).toSet(),
        ),
      ),
    );
    if (picked == null || !mounted) return;
    if (day.contains(picked.id)) {
      showSnack(context, 'Bài tập đã có trong buổi này');
      return;
    }
    _restructure(
      () => day.exercises.add(
        DraftExercise(
          exerciseId: picked.id,
          exerciseName: picked.name,
          nameVi: picked.nameVi,
          thumbnailUrl: picked.thumbnailUrl,
          equipment: picked.equipment,
        ),
      ),
    );
  }

  Future<void> _save() async {
    FocusScope.of(context).unfocus();
    final errors = _draft.validate();
    if (errors.isNotEmpty) {
      setState(() => _errors = errors);
      showSnack(context, _summary(errors));
      scrollToFirstError(context);
      return;
    }
    setState(() => _saving = true);
    final api = ref.read(programApiProvider);
    try {
      final saved = _draft.isNew
          ? await api.create(_draft.toJson())
          : await api.update(_draft.programId!, _draft.toJson());
      ref.invalidate(myProgramsProvider);
      if (!mounted) return;
      showSnack(context, 'Đã lưu giáo án');
      Navigator.of(context).pop(saved);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _saving = false;
        _errors = e.fieldErrors;
      });
      if (e.code == 'VERSION_CONFLICT') {
        await _conflict(e.message);
      } else if (e.code == 'DAY_HAS_PLANNED_SCHEDULES') {
        showSnack(
          context,
          'Buổi bạn xóa còn lịch đã xếp. Hãy hủy các lịch đó trước, rồi lưu lại.',
        );
      } else {
        showSnack(
          context,
          e.fieldErrors.isEmpty ? e.message : _summary(e.fieldErrors),
        );
      }
    } catch (e) {
      if (!mounted) return;
      setState(() => _saving = false);
      showSnack(context, _draft.isNew ? createErrorText(e) : friendlyError(e));
    }
  }

  String _summary(Map<String, String> errors) => errors.length == 1
      ? errors.values.first
      : '${errors.values.first} (và ${errors.length - 1} lỗi khác)';

  Future<void> _conflict(String message) async {
    final reload = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Giáo án đã thay đổi'),
        content: Text(message),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Ở lại'),
          ),
          FilledButton(
            key: const Key('program-conflict-reload'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Tải bản mới'),
          ),
        ],
      ),
    );
    if (reload == true && mounted) {
      _dirty = false;
      Navigator.of(context).pop();
    }
  }

  Future<bool> _confirmDiscard() async =>
      await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: const Text('Bỏ thay đổi?'),
          content: const Text('Những gì bạn vừa nhập chưa được lưu.'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: const Text('Ở lại'),
            ),
            TextButton(
              key: const Key('program-discard'),
              onPressed: () => Navigator.pop(context, true),
              child: const Text('Bỏ thay đổi'),
            ),
          ],
        ),
      ) ??
      false;

  @override
  Widget build(BuildContext context) {
    final d = _draft;
    final scheme = Theme.of(context).colorScheme;
    return PopScope(
      canPop: !_dirty && !_saving,
      onPopInvokedWithResult: (didPop, _) async {
        if (didPop || _saving) return;
        if (await _confirmDiscard() && context.mounted) {
          _dirty = false;
          Navigator.of(context).pop();
        }
      },
      child: GymScaffold(
        appBar: GymAppBar(
          eyebrow: 'THIẾT KẾ LỘ TRÌNH',
          title: d.isNew ? 'Tạo giáo án' : 'Sửa giáo án',
          actions: [
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: BusyButton(
                key: const Key('program-save'),
                compact: true,
                minHeight: 48,
                busy: _saving,
                onPressed: _save,
                label: 'Lưu',
              ),
            ),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 96),
          children: [
            GymCard(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  TextFormField(
                    key: const Key('program-name'),
                    initialValue: d.name,
                    maxLength: ProgramLimits.nameMax,
                    decoration: gymInputDecoration(
                      context,
                      labelText: 'Tên giáo án',
                      prefixIcon: Icons.event_note_rounded,
                    ).copyWith(errorText: _errors['name']),
                    onChanged: (v) {
                      d.name = v;
                      _changed('name');
                    },
                  ),
                  const SizedBox(height: 8),
                  TextFormField(
                    key: const Key('program-description'),
                    initialValue: d.description,
                    maxLength: ProgramLimits.descriptionMax,
                    maxLines: 3,
                    minLines: 1,
                    decoration: gymInputDecoration(
                      context,
                      labelText: 'Mô tả (không bắt buộc)',
                      prefixIcon: Icons.notes_rounded,
                    ).copyWith(errorText: _errors['description']),
                    onChanged: (v) {
                      d.description = v;
                      _changed('description');
                    },
                  ),
                  const SizedBox(height: 4),
                  Wrap(
                    spacing: 8,
                    children: [
                      for (final t in ProgramType.values)
                        ChoiceChip(
                          key: Key('program-type-${t.code}'),
                          label: Text(t.label),
                          selected: d.programType == t,
                          onSelected: (_) {
                            setState(() => d.programType = t);
                            _changed();
                          },
                        ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  Text(
                    d.isNew
                        ? 'Số hiệp, số lần và thời gian nghỉ là kế hoạch bạn tự đặt; bài theo số lần (tối thiểu–tối đa) hoặc theo thời lượng.'
                        : 'Thay đổi chỉ áp cho giáo án và các buổi chưa tập. Buổi bị gỡ vẫn được giữ trong lịch đã xếp.',
                    style: Theme.of(context).textTheme.bodySmall
                        ?.copyWith(color: scheme.onSurfaceVariant),
                  ),
                ],
              ),
            ),
            if (_errors['days'] != null)
              Padding(
                padding: const EdgeInsets.only(top: 10),
                child: Text(
                  _errors['days']!,
                  style: TextStyle(color: scheme.error),
                ),
              ),
            for (var i = 0; i < d.days.length; i++) _dayCard(i),
            const SizedBox(height: 14),
            OutlinedButton.icon(
              key: const Key('program-add-day'),
              style: OutlinedButton.styleFrom(
                foregroundColor: GymColors.heroMid,
                minimumSize: const Size.fromHeight(50),
                side: BorderSide(
                  color: GymColors.vibrantGreen.withValues(alpha: 0.55),
                  width: 1.4,
                ),
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(14),
                ),
                textStyle: const TextStyle(fontWeight: FontWeight.w700),
              ),
              onPressed: d.days.length >= ProgramLimits.maxDays
                  ? null
                  : () => _restructure(d.addDay),
              icon: const Icon(Icons.add_rounded),
              label: Text(
                d.days.length >= ProgramLimits.maxDays
                    ? 'Tối đa ${ProgramLimits.maxDays} buổi'
                    : 'Thêm buổi',
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _dayCard(int i) {
    final d = _draft;
    final day = d.days[i];
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      key: ValueKey('day-${day.key}'),
      padding: const EdgeInsets.only(top: 14),
      child: GymCard(
        padding: const EdgeInsets.fromLTRB(14, 14, 8, 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: TextFormField(
                    key: Key('day-name-$i'),
                    initialValue: day.name,
                    maxLength: ProgramLimits.nameMax,
                    decoration:
                        gymInputDecoration(
                          context,
                          labelText: 'Tên buổi ${i + 1}',
                          prefixIcon: Icons.fitness_center_rounded,
                        ).copyWith(
                          counterText: '',
                          errorText: _errors['days[$i].name'],
                        ),
                    onChanged: (v) {
                      day.name = v;
                      _changed('days[$i].name');
                    },
                  ),
                ),
                const SizedBox(width: 4),
                _MoveButtons(
                  index: i,
                  length: d.days.length,
                  onMove: (delta) =>
                      _restructure(() => ProgramDraft.move(d.days, i, delta)),
                ),
                IconButton(
                  tooltip: 'Xóa buổi',
                  onPressed: d.days.length <= 1
                      ? null
                      : () => _restructure(() => d.days.removeAt(i)),
                  icon: Icon(
                    Icons.delete_outline_rounded,
                    color: d.days.length <= 1 ? null : scheme.error,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            TextFormField(
              key: Key('day-note-$i'),
              initialValue: day.note,
              maxLength: ProgramLimits.noteMax,
              decoration: gymInputDecoration(
                context,
                labelText: 'Ghi chú buổi (không bắt buộc)',
              ).copyWith(isDense: true, counterText: ''),
              onChanged: (v) {
                day.note = v;
                _changed();
              },
            ),
            if (_errors['days[$i].exercises'] != null)
              Padding(
                padding: const EdgeInsets.only(top: 8),
                child: Text(
                  _errors['days[$i].exercises']!,
                  style: TextStyle(color: scheme.error),
                ),
              ),
            for (var j = 0; j < day.exercises.length; j++) _exerciseRow(i, j),
            const SizedBox(height: 8),
            FilledButton.tonalIcon(
              key: Key('day-add-exercise-$i'),
              style: FilledButton.styleFrom(
                backgroundColor: GymColors.vibrantGreen.withValues(alpha: 0.12),
                foregroundColor: GymColors.heroMid,
                shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12),
                ),
                textStyle: const TextStyle(fontWeight: FontWeight.w700),
              ),
              onPressed:
                  day.exercises.length >= ProgramLimits.maxExercisesPerDay
                  ? null
                  : () => _addExercise(day),
              icon: const Icon(Icons.add_rounded, size: 18),
              label: const Text('Thêm bài từ thư viện'),
            ),
          ],
        ),
      ),
    );
  }

  /// Cảnh báo bài ẩn (server) / thiếu thiết bị (app) kèm nút "Gợi ý thay".
  List<Widget> _warnings(DraftDay day, int j, DraftExercise e, String path) {
    final missing = _missingEquipment(e);
    final hidden = e.warning != null || !e.active;
    if (!hidden && missing.isEmpty) return const [];
    const style = TextStyle(
      color: Color(0xFFB45309),
      fontSize: 12,
      fontWeight: FontWeight.w600,
    );
    return [
      if (hidden)
        Text(
          e.warning ?? 'Bài đã ngừng sử dụng',
          key: Key('$path.warning'),
          style: style,
        ),
      if (missing.isNotEmpty)
        Text(
          'Thiếu thiết bị: ${missing.join(', ')}',
          key: Key('$path.equipment-warning'),
          style: style,
        ),
      TextButton.icon(
        key: Key('$path.suggest'),
        style: TextButton.styleFrom(
          padding: EdgeInsets.zero,
          minimumSize: const Size(0, 32),
          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
        ),
        onPressed: () => _suggest(day, j),
        icon: const Icon(Icons.swap_horiz_rounded, size: 18),
        label: const Text('Gợi ý thay'),
      ),
    ];
  }

  Widget _exerciseRow(int i, int j) {
    final day = _draft.days[i];
    final e = day.exercises[j];
    final path = 'days[$i].exercises[$j]';
    final exerciseError = _errors['$path.exerciseId'];
    final scheme = Theme.of(context).colorScheme;

    return Container(
      key: ValueKey('exercise-${e.key}'),
      margin: const EdgeInsets.only(top: 10, right: 6),
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: scheme.surfaceContainerLowest,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: scheme.outlineVariant.withValues(alpha: 0.6)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              ExerciseThumbnail(url: e.thumbnailUrl, size: 44),
              const SizedBox(width: 10),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.only(top: 2),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        e.displayName,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontWeight: FontWeight.w700,
                          fontSize: 15,
                          height: 1.25,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        'Bài ${j + 1}/${day.exercises.length}',
                        style: TextStyle(
                          fontSize: 12,
                          color: scheme.onSurfaceVariant,
                        ),
                      ),
                      if (exerciseError != null)
                        Text(
                          exerciseError,
                          style: TextStyle(color: scheme.error, fontSize: 12),
                        ),
                      ..._warnings(day, j, e, path),
                    ],
                  ),
                ),
              ),
              _ExerciseMenu(
                key: Key('$path.menu'),
                canUp: j > 0,
                canDown: j < day.exercises.length - 1,
                onMove: (delta) => _restructure(
                  () => ProgramDraft.move(day.exercises, j, delta),
                ),
                onRemove: () => _restructure(() => day.exercises.removeAt(j)),
              ),
            ],
          ),
          const SizedBox(height: 12),
          // Cách tính mục tiêu: chọn trước, các ô bên dưới đổi theo.
          SizedBox(
            width: double.infinity,
            child: SegmentedButton<bool>(
              key: Key('$path.byDuration'),
              showSelectedIcon: false,
              style: SegmentedButton.styleFrom(
                visualDensity: VisualDensity.compact,
                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
              ),
              segments: const [
                ButtonSegment(
                  value: false,
                  icon: Icon(Icons.repeat_rounded, size: 18),
                  label: Text('Số lần'),
                ),
                ButtonSegment(
                  value: true,
                  icon: Icon(Icons.timer_outlined, size: 18),
                  label: Text('Thời gian'),
                ),
              ],
              selected: {e.byDuration},
              onSelectionChanged: (s) =>
                  _restructure(() => e.byDuration = s.first),
            ),
          ),
          const SizedBox(height: 12),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _number(
                '$path.targetSets',
                'Số hiệp',
                'hiệp',
                e.sets,
                (v) => e.sets = v,
              ),
              const SizedBox(width: 10),
              _number(
                '$path.restSeconds',
                'Nghỉ giữa hiệp',
                'giây',
                e.rest,
                (v) => e.rest = v,
              ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (e.byDuration)
                _number(
                  '$path.targetDurationSeconds',
                  'Thời lượng mỗi hiệp',
                  'giây',
                  e.duration,
                  (v) => e.duration = v,
                  maxLength: 4,
                  hint: 'VD: 30',
                )
              else ...[
                _number(
                  '$path.targetRepsMin',
                  'Số lần',
                  'lần',
                  e.reps,
                  (v) => e.reps = v,
                  hint: 'VD: 10',
                ),
                const SizedBox(width: 10),
                _number(
                  '$path.targetRepsMax',
                  'Đến (tùy chọn)',
                  'lần',
                  e.repsMax,
                  (v) => e.repsMax = v,
                  hint: 'VD: 12',
                ),
              ],
            ],
          ),
          if (!e.byDuration) ...[
            const SizedBox(height: 10),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _number(
                  '$path.targetWeightKg',
                  'Mức tạ (tùy chọn)',
                  'kg',
                  e.weight,
                  (v) => e.weight = v,
                  decimal: true,
                  hint: 'VD: 20',
                ),
              ],
            ),
          ],
          const SizedBox(height: 10),
          _fieldLabel('Ghi chú'),
          TextFormField(
            key: Key('$path.note'),
            initialValue: e.note,
            maxLength: ProgramLimits.noteMax,
            minLines: 1,
            maxLines: 3,
            decoration: gymInputDecoration(
              context,
              hintText: 'VD: giữ lưng thẳng, hạ chậm',
            ).copyWith(
              isDense: true,
              counterText: '',
              errorText: _errors['$path.note'],
              errorMaxLines: 2,
            ),
            onChanged: (v) {
              e.note = v;
              _changed('$path.note');
            },
          ),
        ],
      ),
    );
  }

  Widget _fieldLabel(String text) => Padding(
    padding: const EdgeInsets.only(left: 2, bottom: 6),
    child: Text(
      text,
      maxLines: 2,
      overflow: TextOverflow.ellipsis,
      style: TextStyle(
        fontSize: 12.5,
        fontWeight: FontWeight.w600,
        color: Theme.of(context).colorScheme.onSurfaceVariant,
      ),
    ),
  );

  /// Ô số: nhãn nằm trên ô (không nổi trong ô) để không bị cắt khi ô hẹp; số to, đơn vị nhỏ bên phải.
  Widget _number(
    String path,
    String label,
    String unit,
    String value,
    ValueChanged<String> onChanged, {
    bool decimal = false,
    String? hint,
    int maxLength = 3,
  }) => Expanded(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _fieldLabel(label),
        TextFormField(
          key: Key(path),
          initialValue: value,
          keyboardType: decimal
              ? const TextInputType.numberWithOptions(decimal: true)
              : TextInputType.number,
          inputFormatters: decimal
              ? [
                  FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]')),
                  LengthLimitingTextInputFormatter(6),
                ]
              : [
                  FilteringTextInputFormatter.digitsOnly,
                  LengthLimitingTextInputFormatter(maxLength),
                ],
          style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700),
          decoration:
              gymInputDecoration(
                context,
                hintText: hint,
              ).copyWith(
                isDense: true,
                suffixText: unit,
                suffixStyle: TextStyle(
                  fontSize: 13,
                  color: Theme.of(context).colorScheme.onSurfaceVariant,
                ),
                hintStyle: TextStyle(
                  fontSize: 14,
                  fontWeight: FontWeight.w400,
                  color: Theme.of(context).colorScheme.outline,
                ),
                contentPadding: const EdgeInsets.symmetric(
                  horizontal: 12,
                  vertical: 12,
                ),
                errorText: _errors[path],
                errorMaxLines: 3,
              ),
          onChanged: (v) {
            onChanged(v);
            _changed(path);
          },
        ),
      ],
    ),
  );
}

/// Lên / xuống / bỏ bài gom vào một menu để dành chỗ cho tên bài.
class _ExerciseMenu extends StatelessWidget {
  const _ExerciseMenu({
    super.key,
    required this.canUp,
    required this.canDown,
    required this.onMove,
    required this.onRemove,
  });

  final bool canUp;
  final bool canDown;
  final ValueChanged<int> onMove;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) => PopupMenuButton<String>(
    tooltip: 'Tùy chọn bài',
    icon: const Icon(Icons.more_vert_rounded),
    onSelected: (v) => switch (v) {
      'up' => onMove(-1),
      'down' => onMove(1),
      _ => onRemove(),
    },
    itemBuilder: (_) => [
      PopupMenuItem(
        value: 'up',
        enabled: canUp,
        child: const ListTile(
          dense: true,
          contentPadding: EdgeInsets.zero,
          leading: Icon(Icons.arrow_upward_rounded),
          title: Text('Chuyển lên'),
        ),
      ),
      PopupMenuItem(
        value: 'down',
        enabled: canDown,
        child: const ListTile(
          dense: true,
          contentPadding: EdgeInsets.zero,
          leading: Icon(Icons.arrow_downward_rounded),
          title: Text('Chuyển xuống'),
        ),
      ),
      const PopupMenuItem(
        value: 'remove',
        child: ListTile(
          dense: true,
          contentPadding: EdgeInsets.zero,
          leading: Icon(Icons.delete_outline_rounded),
          title: Text('Bỏ bài khỏi buổi'),
        ),
      ),
    ],
  );
}

class _MoveButtons extends StatelessWidget {
  const _MoveButtons({
    required this.index,
    required this.length,
    required this.onMove,
  });

  final int index;
  final int length;
  final ValueChanged<int> onMove;

  @override
  Widget build(BuildContext context) => Row(
    mainAxisSize: MainAxisSize.min,
    children: [
      IconButton(
        tooltip: 'Lên',
        visualDensity: VisualDensity.compact,
        onPressed: index == 0 ? null : () => onMove(-1),
        icon: const Icon(Icons.arrow_upward_rounded, size: 19),
      ),
      IconButton(
        tooltip: 'Xuống',
        visualDensity: VisualDensity.compact,
        onPressed: index == length - 1 ? null : () => onMove(1),
        icon: const Icon(Icons.arrow_downward_rounded, size: 19),
      ),
    ],
  );
}

/// Danh sách bài thay thế từ `/exercises/{id}/alternatives`; chọn một bài để trả về.
class _SubstituteSheet extends ConsumerStatefulWidget {
  const _SubstituteSheet({required this.exerciseId, required this.taken});

  final String exerciseId;

  /// Bài đã có trong buổi, không gợi ý lại.
  final Set<String> taken;

  @override
  ConsumerState<_SubstituteSheet> createState() => _SubstituteSheetState();
}

class _SubstituteSheetState extends ConsumerState<_SubstituteSheet> {
  late Future<List<ExerciseSummary>> _future = _load();

  Future<List<ExerciseSummary>> _load() async => [
    for (final a in await ref
        .read(exerciseApiProvider)
        .alternatives(widget.exerciseId, limit: 10))
      if (!widget.taken.contains(a.id)) a,
  ];

  @override
  Widget build(BuildContext context) => SafeArea(
    child: ConstrainedBox(
      constraints: BoxConstraints(
        maxHeight: MediaQuery.sizeOf(context).height * 0.6,
      ),
      child: FutureBuilder<List<ExerciseSummary>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.hasError) {
            return Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Text('Không tải được gợi ý thay thế'),
                  TextButton(
                    key: const Key('suggest-retry'),
                    onPressed: () => setState(() => _future = _load()),
                    child: const Text('Thử lại'),
                  ),
                ],
              ),
            );
          }
          final items = snapshot.data;
          if (items == null) {
            return const Padding(
              padding: EdgeInsets.all(32),
              child: Center(child: CircularProgressIndicator()),
            );
          }
          if (items.isEmpty) {
            return const Padding(
              padding: EdgeInsets.all(20),
              child: Text('Chưa có bài thay thế phù hợp với thiết bị của bạn'),
            );
          }
          return ListView(
            shrinkWrap: true,
            children: [
              const Padding(
                padding: EdgeInsets.fromLTRB(16, 16, 16, 4),
                child: Text(
                  'Gợi ý thay (giữ nguyên số hiệp, số lần, nghỉ, ghi chú)',
                  style: TextStyle(fontWeight: FontWeight.w700),
                ),
              ),
              for (final a in items)
                ListTile(
                  key: Key('substitute-${a.id}'),
                  leading: ExerciseThumbnail(url: a.thumbnailUrl, size: 40),
                  title: Text(a.name),
                  onTap: () => Navigator.of(context).pop(a),
                ),
            ],
          );
        },
      ),
    ),
  );
}
