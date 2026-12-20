import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../../core/format/number_format.dart';
import '../../../core/network/api_client.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/workout_widgets.dart';
import '../../auth/presentation/auth_widgets.dart';
import '../../dashboard/application/dashboard_providers.dart';
import '../../health/application/health_profile_controller.dart';
import '../../profile/application/progress_providers.dart';
import '../application/weight_providers.dart';
import '../data/weight_api.dart';
import '../data/weight_models.dart';

/// "Cập nhật cân nặng" (UAT 16): chọn ngày (mặc định hôm nay, không chọn tương lai) và cân
/// nặng → `PUT /weight-logs/{date}`; xong tải lại chỉ số, xu hướng, lịch sử, dashboard.
Future<void> showWeightUpdate(BuildContext context, WidgetRef ref) async {
  final result = await showModalBottomSheet<WeightUpdateResult>(
    context: context,
    isScrollControlled: true,
    builder: (_) => const WeightFormSheet(),
  );
  if (result == null) return;
  ref.invalidate(weightLogsProvider);
  ref.invalidate(weightTrendProvider);
  ref.invalidate(healthMetricsProvider);
  ref.invalidate(healthProfileProvider);
  ref.invalidate(dashboardProvider);
  ref.invalidate(progressSummaryProvider);
  if (!context.mounted) return;
  showSnack(
    context,
    result.metricsUpdated
        ? 'Đã lưu cân nặng và tính lại BMI, BMR, TDEE.'
        : 'Đã lưu cân nặng.',
  );
}

/// Trả [WeightUpdateResult] qua Navigator.pop khi lưu thành công.
class WeightFormSheet extends ConsumerStatefulWidget {
  const WeightFormSheet({super.key});

  @override
  ConsumerState<WeightFormSheet> createState() => _WeightFormSheetState();
}

class _WeightFormSheetState extends ConsumerState<WeightFormSheet> {
  final _formKey = GlobalKey<FormState>();
  final _weight = TextEditingController();
  final _note = TextEditingController();
  DateTime _date = today();
  bool _saving = false;
  String? _error;
  Map<String, String> _fieldErrors = const {};

  @override
  void dispose() {
    _weight.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _pickDate() async {
    final picked = await showDatePicker(
      context: context,
      initialDate: _date,
      firstDate: DateTime(2000),
      lastDate: today(),
    );
    if (picked != null) setState(() => _date = dateOnly(picked));
  }

  String? _validateWeight(String? v) {
    final kg = parseViDecimal(v ?? '');
    if (kg == null) return 'Nhập số, tối đa 1 chữ số lẻ (vd. 65,5)';
    if (kg < 30 || kg > 300) return 'Cân nặng từ 30 đến 300 kg';
    return _fieldErrors['weightKg'];
  }

  Future<void> _submit() async {
    setState(() => _fieldErrors = const {});
    if (_saving || !_formKey.currentState!.validate()) return;
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final result = await ref
          .read(weightApiProvider)
          .put(
            date: _date,
            weightKg: parseViDecimal(_weight.text)!,
            note: _note.text.trim().isEmpty ? null : _note.text.trim(),
          );
      if (!mounted) return;
      Navigator.of(context).pop(result);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _saving = false;
        _fieldErrors = e.fieldErrors;
        _error = e.fieldErrors['loggedDate'] ?? e.fieldErrors['note'] ?? friendlyError(e);
      });
      _formKey.currentState?.validate();
    } on NetworkException catch (e) {
      if (!mounted) return;
      setState(() {
        _saving = false;
        _error = friendlyError(e);
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _saving = false;
        _error = 'Không lưu được cân nặng, vui lòng thử lại.';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return SafeArea(
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(
          20,
          18,
          20,
          20 + MediaQuery.of(context).viewInsets.bottom,
        ),
        child: Form(
          key: _formKey,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const GymSectionHeader(
                icon: Icons.monitor_weight_outlined,
                title: 'Cập nhật cân nặng',
              ),
              const SizedBox(height: 14),
              Material(
                color: scheme.surfaceContainerLowest,
                borderRadius: BorderRadius.circular(14),
                child: ListTile(
                  key: const Key('weight-date'),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(14),
                    side: BorderSide(color: scheme.outlineVariant),
                  ),
                  leading: const Icon(
                    Icons.event_rounded,
                    color: AppColors.primary,
                  ),
                  title: Text(
                    '${viWeekday(_date)}, ${viDate(_date)}',
                    style: const TextStyle(fontWeight: FontWeight.w700),
                  ),
                  subtitle: const Text('Ngày đã có cân nặng sẽ được ghi đè.'),
                  trailing: const Icon(Icons.edit_calendar_rounded),
                  onTap: _saving ? null : _pickDate,
                ),
              ),
              const SizedBox(height: 12),
              TextFormField(
                key: const Key('weight-kg'),
                controller: _weight,
                enabled: !_saving,
                autofocus: true,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                ),
                decoration: gymInputDecoration(
                  context,
                  labelText: 'Cân nặng',
                  suffixText: 'kg',
                  prefixIcon: Icons.scale_outlined,
                ),
                validator: _validateWeight,
              ),
              const SizedBox(height: 12),
              TextFormField(
                key: const Key('weight-note'),
                controller: _note,
                enabled: !_saving,
                maxLength: 500,
                decoration: gymInputDecoration(
                  context,
                  labelText: 'Ghi chú (không bắt buộc)',
                  hintText: 'Vd. sau khi ngủ dậy',
                  prefixIcon: Icons.notes_rounded,
                ),
              ),
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.only(bottom: 12),
                  child: AuthNoticeBanner(message: _error!),
                ),
              AuthPrimaryButton(
                buttonKey: const Key('weight-save'),
                label: 'Lưu',
                icon: Icons.check_rounded,
                busy: _saving,
                onPressed: _submit,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
