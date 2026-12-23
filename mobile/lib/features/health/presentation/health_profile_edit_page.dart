import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../../core/format/number_format.dart';
import '../../../core/network/api_client.dart';
import '../../../core/network/error_text.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/workout_widgets.dart';
import '../../dashboard/application/dashboard_providers.dart';
import '../application/health_profile_controller.dart';
import '../data/health_api.dart';
import '../data/health_models.dart';

/// Sửa hồ sơ sức khỏe (`PUT /health/profile`). Không có cân nặng hiện tại: sau onboarding
/// cân nặng chỉ đổi qua nhật ký cân nặng. Backend tính lại chỉ số và mục tiêu.
class HealthProfileEditPage extends ConsumerWidget {
  const HealthProfileEditPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final profile = ref.watch(healthProfileProvider);
    return GymScaffold(
      appBar: const GymAppBar(eyebrow: 'HỒ SƠ SỨC KHỎE', title: 'Sửa hồ sơ'),
      body: profile.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => GymStateView(
          icon: Icons.error_outline_rounded,
          message: friendlyError(e, fallback: 'Không tải được hồ sơ sức khỏe.'),
          action: FilledButton(
            onPressed: () => ref.invalidate(healthProfileProvider),
            child: const Text('Thử lại'),
          ),
        ),
        data: (p) => p == null
            ? const GymStateView(
                icon: Icons.person_off_outlined,
                message: 'Bạn chưa có hồ sơ sức khỏe.',
              )
            : _Form(initial: p),
      ),
    );
  }
}

class _Form extends ConsumerStatefulWidget {
  const _Form({required this.initial});

  final HealthProfileInput initial;

  @override
  ConsumerState<_Form> createState() => _FormState();
}

class _FormState extends ConsumerState<_Form> {
  late DateTime _dob = widget.initial.dateOfBirth;
  late Gender _gender = widget.initial.gender;
  late CalculationSex _sex = widget.initial.calculationSex;
  late ActivityLevel _activity = widget.initial.activityLevel;
  late FitnessGoal _goal = widget.initial.fitnessGoal;
  late TrainingExperience _exp = widget.initial.trainingExperience;
  late final _height = TextEditingController(
    text: formatViCompact(widget.initial.heightCm, maxDecimals: 1),
  );
  late final _target = TextEditingController(
    text: widget.initial.targetWeightKg == null
        ? ''
        : formatViCompact(widget.initial.targetWeightKg!, maxDecimals: 1),
  );
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _height.dispose();
    _target.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final height = parseViDecimal(_height.text);
    final targetText = _target.text.trim();
    final target = targetText.isEmpty ? null : parseViDecimal(targetText);
    if (height == null || height < 100 || height > 250) {
      return _fail('Chiều cao từ 100 đến 250 cm.');
    }
    if (targetText.isNotEmpty && (target == null || target < 30 || target > 300)) {
      return _fail('Cân nặng mục tiêu từ 30 đến 300 kg.');
    }
    final targetError = targetWeightError(
      _goal,
      widget.initial.currentWeightKg,
      target,
    );
    if (targetError != null) return _fail(targetError);
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final result = await ref
          .read(healthApiProvider)
          .update(
            HealthProfileInput(
              dateOfBirth: _dob,
              gender: _gender,
              calculationSex: _sex,
              heightCm: height,
              currentWeightKg: widget.initial.currentWeightKg,
              activityLevel: _activity,
              fitnessGoal: _goal,
              trainingExperience: _exp,
              targetWeightKg: target,
            ),
          );
      ref.invalidate(healthProfileProvider);
      ref.invalidate(healthMetricsProvider);
      ref.invalidate(dashboardProvider);
      if (!mounted) return;
      showSnack(
        context,
        result.isComplete
            ? 'Đã lưu hồ sơ và tính lại mục tiêu.'
            : incompleteReasonText(result.incompleteReason),
      );
      Navigator.of(context).pop();
    } on ApiException catch (e) {
      _fail(e.fieldErrors.values.firstOrNull ?? friendlyError(e));
    } catch (e) {
      _fail(friendlyError(e, fallback: 'Không lưu được hồ sơ, vui lòng thử lại.'));
    }
  }

  void _fail(String message) {
    if (!mounted) return;
    setState(() {
      _saving = false;
      _error = message;
    });
    showSnack(context, message);
  }

  Widget _chips<T>(
    List<T> values,
    T selected,
    String Function(T) label,
    String Function(T) api,
    ValueChanged<T> onSelect,
  ) => Wrap(
    spacing: 8,
    runSpacing: 8,
    children: [
      for (final v in values)
        ChoiceChip(
          key: Key('edit-${api(v)}'),
          label: Text(label(v)),
          selected: v == selected,
          onSelected: _saving ? null : (_) => setState(() => onSelect(v)),
        ),
    ],
  );

  Widget _label(String text) => Padding(
    padding: const EdgeInsets.only(top: 16, bottom: 8),
    child: Text(text, style: const TextStyle(fontWeight: FontWeight.w700)),
  );

  @override
  Widget build(BuildContext context) => ListView(
    padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
    children: [
      _label('Giới tính'),
      _chips(Gender.values, _gender, (v) => v.label, (v) => v.api, (v) => _gender = v),
      _label('Giới tính dùng để tính (BMR)'),
      _chips(
        CalculationSex.values,
        _sex,
        (v) => v.label,
        (v) => 'sex-${v.api}',
        (v) => _sex = v,
      ),
      _label('Ngày sinh'),
      OutlinedButton.icon(
        key: const Key('edit-dob'),
        onPressed: _saving
            ? null
            : () async {
                final picked = await showDatePicker(
                  context: context,
                  initialDate: _dob,
                  firstDate: DateTime(1900),
                  lastDate: DateTime.now(),
                );
                if (picked != null) setState(() => _dob = dateOnly(picked));
              },
        icon: const Icon(Icons.cake_outlined),
        label: Text(viDate(dateOnly(_dob))),
      ),
      _label('Chiều cao'),
      TextField(
        key: const Key('edit-height'),
        controller: _height,
        enabled: !_saving,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: gymInputDecoration(context, suffixText: 'cm'),
      ),
      _label('Cân nặng mục tiêu (không bắt buộc)'),
      TextField(
        key: const Key('edit-target'),
        controller: _target,
        enabled: !_saving,
        keyboardType: const TextInputType.numberWithOptions(decimal: true),
        decoration: gymInputDecoration(
          context,
          suffixText: 'kg',
          helperText:
              'Cân nặng hiện tại (${formatViCompact(widget.initial.currentWeightKg, maxDecimals: 1)} kg) '
              'đổi ở mục Cập nhật cân nặng.',
        ),
      ),
      _label('Mục tiêu'),
      _chips(FitnessGoal.values, _goal, (v) => v.label, (v) => v.api, (v) => _goal = v),
      _label('Mức hoạt động'),
      _chips(ActivityLevel.values, _activity, (v) => v.label, (v) => v.api, (v) => _activity = v),
      _label('Kinh nghiệm tập luyện'),
      _chips(TrainingExperience.values, _exp, (v) => v.label, (v) => v.api, (v) => _exp = v),
      if (_error != null)
        Padding(
          padding: const EdgeInsets.only(top: 14),
          child: Text(
            _error!,
            key: const Key('edit-error'),
            style: TextStyle(color: Theme.of(context).colorScheme.error),
          ),
        ),
      const SizedBox(height: 20),
      BusyButton(
        key: const Key('edit-save'),
        busy: _saving,
        onPressed: _save,
        label: 'Lưu hồ sơ',
      ),
    ],
  );
}
