import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../../workout/program/application/program_draft.dart';
import '../../../workout/workout_widgets.dart';
import '../../data/ai_models.dart';
import '../data/insight_api.dart';
import '../data/insight_models.dart';
import 'insight_errors.dart';

/// Mở hộp gợi ý giáo án. Trả bản nháp khi người dùng bấm "Chỉnh và lưu"; null nếu đóng.
Future<ProgramDraft?> showProgramSuggestionSheet(BuildContext context) =>
    showModalBottomSheet<ProgramDraft>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => const ProgramSuggestionSheet(),
    );

enum _Phase { form, loading, preview, error }

class ProgramSuggestionSheet extends ConsumerStatefulWidget {
  const ProgramSuggestionSheet({super.key});

  @override
  ConsumerState<ProgramSuggestionSheet> createState() =>
      _ProgramSuggestionSheetState();
}

class _ProgramSuggestionSheetState
    extends ConsumerState<ProgramSuggestionSheet> {
  int _days = 3;
  ProgramEquipment _equipment = ProgramEquipment.gym;
  int _minutes = 45;

  _Phase _phase = _Phase.form;
  ProgramSuggestion? _result;
  String? _error;

  /// Cùng key cho lần gửi lại cùng nội dung (mất mạng không tạo gợi ý trùng, không tốn thêm lượt);
  /// đổi nội dung hoặc bấm "Tạo lại" thì sinh key mới.
  String? _requestId;
  String? _requestSig;

  Future<void> _submit({bool regenerate = false}) async {
    final sig = '$_days|${_equipment.code}|$_minutes';
    if (regenerate || _requestId == null || _requestSig != sig) {
      _requestId = newRequestId();
      _requestSig = sig;
    }
    setState(() {
      _phase = _Phase.loading;
      _error = null;
    });
    try {
      final result = await ref
          .read(insightApiProvider)
          .suggestProgram(
            daysPerWeek: _days,
            equipment: _equipment,
            sessionMinutes: _minutes,
            clientRequestId: _requestId!,
          );
      if (!mounted) return;
      setState(() {
        _result = result;
        _phase = _Phase.preview;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = insightErrorText(e);
        _phase = _Phase.error;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          16,
          0,
          16,
          16 + MediaQuery.of(context).viewInsets.bottom,
        ),
        child: ConstrainedBox(
          constraints: BoxConstraints(
            maxHeight: MediaQuery.of(context).size.height * 0.85,
          ),
          child: switch (_phase) {
            _Phase.form => _form(context),
            _Phase.loading => _loading(),
            _Phase.preview => _preview(context),
            _Phase.error => _errorView(context),
          },
        ),
      ),
    );
  }

  Widget _chips<T>({
    required String title,
    required List<T> values,
    required T selected,
    required String Function(T) label,
    required ValueChanged<T> onSelected,
    String keyPrefix = '',
  }) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Padding(
        padding: const EdgeInsets.only(top: 12, bottom: 6),
        child: Text(title, style: const TextStyle(fontWeight: FontWeight.w800)),
      ),
      Wrap(
        spacing: 8,
        runSpacing: 4,
        children: [
          for (final v in values)
            ChoiceChip(
              key: Key('$keyPrefix$v'),
              label: Text(label(v)),
              selected: v == selected,
              onSelected: (_) => onSelected(v),
            ),
        ],
      ),
    ],
  );

  Widget _form(BuildContext context) => SingleChildScrollView(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'AI gợi ý giáo án',
          style: Theme.of(context).textTheme.titleLarge
              ?.copyWith(fontWeight: FontWeight.w800),
        ),
        _chips<int>(
          title: 'Số buổi mỗi tuần',
          values: const [2, 3, 4, 5, 6],
          selected: _days,
          label: (v) => '$v buổi',
          onSelected: (v) => setState(() => _days = v),
          keyPrefix: 'days-',
        ),
        _chips<ProgramEquipment>(
          title: 'Dụng cụ',
          values: ProgramEquipment.values,
          selected: _equipment,
          label: (v) => v.label,
          onSelected: (v) => setState(() => _equipment = v),
          keyPrefix: 'equip-',
        ),
        _chips<int>(
          title: 'Thời lượng mỗi buổi',
          values: const [30, 45, 60, 90],
          selected: _minutes,
          label: (v) => '$v phút',
          onSelected: (v) => setState(() => _minutes = v),
          keyPrefix: 'min-',
        ),
        const SizedBox(height: 16),
        FilledButton.icon(
          key: const Key('program-suggest-submit'),
          onPressed: _submit,
          icon: const Icon(Icons.auto_awesome_rounded, size: 18),
          label: const Text('Tạo giáo án'),
        ),
        const SizedBox(height: 6),
        Text(
          'AI chỉ tạo bản nháp, bạn xem và chỉnh trước khi lưu.',
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    ),
  );

  Widget _loading() => const Padding(
    padding: EdgeInsets.symmetric(vertical: 40),
    child: Column(
      key: Key('program-suggest-loading'),
      mainAxisSize: MainAxisSize.min,
      children: [
        CircularProgressIndicator(),
        SizedBox(height: 16),
        Text(
          'AI đang soạn giáo án, có thể mất 10–30 giây. Vui lòng chờ...',
          textAlign: TextAlign.center,
        ),
      ],
    ),
  );

  Widget _errorView(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 24),
    child: Column(
      key: const Key('program-suggest-error'),
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(_error ?? '', textAlign: TextAlign.center),
        const SizedBox(height: 16),
        FilledButton(
          key: const Key('program-suggest-retry'),
          onPressed: _submit,
          child: const Text('Thử lại'),
        ),
        TextButton(
          onPressed: () => setState(() => _phase = _Phase.form),
          child: const Text('Đổi lựa chọn'),
        ),
      ],
    ),
  );

  Widget _preview(BuildContext context) {
    final r = _result!;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Flexible(
          child: ListView(
            shrinkWrap: true,
            children: [
              Text(
                r.name,
                key: const Key('program-suggest-name'),
                style: Theme.of(context).textTheme.titleLarge
                    ?.copyWith(fontWeight: FontWeight.w800),
              ),
              if (r.rationale != null && r.rationale!.isNotEmpty)
                Padding(
                  padding: const EdgeInsets.only(top: 6),
                  child: Text(r.rationale!),
                ),
              for (final day in r.days) ...[
                Padding(
                  padding: const EdgeInsets.only(top: 14, bottom: 4),
                  child: Text(
                    day.name,
                    style: const TextStyle(fontWeight: FontWeight.w800),
                  ),
                ),
                for (final e in day.exercises)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    leading: ExerciseThumbnail(url: e.thumbnailUrl, size: 44),
                    title: Text(e.exerciseName),
                    subtitle: Text(
                      planText(e.targetSets, e.targetReps, e.restSeconds),
                    ),
                  ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 10),
        FilledButton.icon(
          key: const Key('program-suggest-edit'),
          style: FilledButton.styleFrom(
            backgroundColor: GymColors.vibrantGreen,
          ),
          onPressed: () => Navigator.of(context).pop(r.toDraft()),
          icon: const Icon(Icons.edit_rounded, size: 18),
          label: const Text('Chỉnh và lưu'),
        ),
        TextButton.icon(
          key: const Key('program-suggest-regenerate'),
          onPressed: r.suggestionsLeft != 0
              ? () => _submit(regenerate: true)
              : null,
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: Text(
            r.suggestionsLeft < 0
                ? 'Tạo lại'
                : r.suggestionsLeft > 0
                ? 'Tạo lại (còn ${r.suggestionsLeft} lượt)'
                : 'Hết lượt gợi ý hôm nay',
          ),
        ),
      ],
    );
  }
}
