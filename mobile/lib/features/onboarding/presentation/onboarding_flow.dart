import '../../ai/consent/application/consent_providers.dart';
import '../../ai/consent/data/consent_api.dart';
import '../../ai/consent/presentation/consent_page.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/format/date_format.dart';
import '../../../core/format/number_format.dart';
import '../../../core/network/api_client.dart';
import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/ui/gym_ui.dart';
import '../../../core/ui/ruler_picker.dart';
import '../../auth/application/auth_controller.dart';
import '../../auth/presentation/logout_button.dart';
import '../../exercise/application/equipment_preferences.dart';
import '../../exercise/presentation/equipment_selection_page.dart';
import '../../health/data/health_api.dart';
import '../../health/data/health_models.dart';
import '../../health/presentation/food_avoid_picker.dart';
import '../../health/presentation/health_result_view.dart';
import '../../workout/workout_widgets.dart';
import '../data/onboarding_draft.dart';

const _stepCount = 12;

/// Onboarding 11 bước (docs/52 D5) chặn sau đăng nhập khi chưa có hồ sơ sức khỏe:
/// ... → xác nhận → `POST /health/profile` → kết quả → chọn thiết bị (nếu chưa) → [onFinished].
/// Nháp lưu cục bộ sau mỗi thay đổi; mọi chỉ số do backend tính.
class OnboardingFlow extends ConsumerStatefulWidget {
  const OnboardingFlow({super.key, required this.onFinished});

  final VoidCallback onFinished;

  @override
  ConsumerState<OnboardingFlow> createState() => _OnboardingFlowState();
}

class _OnboardingFlowState extends ConsumerState<OnboardingFlow> {
  OnboardingDraft? _draft;
  final _name = TextEditingController();
  bool _busy = false;
  bool _finishing = false;
  String? _error;
  HealthResult? _result;
  late final String _userId;

  @override
  void initState() {
    super.initState();
    final auth = ref.read(authControllerProvider).value;
    final user = (auth as Authenticated).user;
    _userId = user.id;
    _load(user.fullName);
  }

  Future<void> _load(String fallbackName) async {
    final saved = await ref.read(onboardingDraftStoreProvider).load(_userId);
    if (!mounted) return;
    final draft = saved ?? OnboardingDraft();
    draft.displayName ??= fallbackName;
    draft.step = draft.step.clamp(0, _stepCount - 1);
    _name.text = draft.displayName!;
    setState(() => _draft = draft);
  }

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  void _change(VoidCallback edit) {
    setState(() {
      edit();
      _error = null;
    });
    ref.read(onboardingDraftStoreProvider).save(_userId, _draft!);
  }

  bool get _canNext {
    final d = _draft!;
    return switch (d.step) {
      0 => _name.text.trim().isNotEmpty,
      1 => d.goal != null,
      2 => d.gender != null,
      3 => d.calculationSex != null,
      4 => d.dateOfBirth != null,
      7 => _targetError(d, d.targetWeightKg ?? d.weightKg) == null,
      8 => d.activityLevel != null,
      9 => d.experience != null,
      11 => d.toInput() != null && _targetError(d, d.targetWeightKg) == null,
      _ => true,
    };
  }

  String? _targetError(OnboardingDraft d, double? target) =>
      targetWeightError(d.goal, d.weightKg, target);

  void _back() {
    if (_draft!.step > 0 && !_busy) _change(() => _draft!.step--);
  }

  Future<void> _next() async {
    final d = _draft!;
    if (_busy || !_canNext) return;
    if (d.step == 0) {
      final name = _name.text.trim();
      if (!await _guard(() async {
        await ref.read(healthApiProvider).updateDisplayName(name);
        ref.read(authControllerProvider.notifier).updateUser(fullName: name);
      })) {
        return;
      }
      d.displayName = name;
    }
    if (d.step == 7) d.targetWeightKg ??= d.weightKg;
    if (d.step == _stepCount - 1) return _submit();
    _change(() => d.step++);
  }

  /// Chạy [action]; lỗi API/mạng hiện ở màn, trả false.
  Future<bool> _guard(Future<void> Function() action) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      if (mounted) setState(() => _busy = false);
      return true;
    } on ApiException catch (e) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = e.fieldErrors.values.firstOrNull ?? friendlyError(e);
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _busy = false;
          _error = friendlyError(e);
        });
      }
    }
    return false;
  }

  Future<void> _submit() async {
    final input = _draft!.toInput()!;
    HealthResult? result;
    final ok = await _guard(() async {
      result = await ref.read(healthApiProvider).create(input);
      await ref.read(onboardingDraftStoreProvider).clear(_userId);
    });
    final avoid = _draft!.avoidFoods;
    if (ok && avoid.isNotEmpty) {
      // Hồ sơ đã tạo: lỗi ở đây không chặn onboarding, người dùng sửa lại trong tab Cá nhân.
      try {
        await ref.read(healthApiProvider).saveAvoidFoods(avoid);
      } catch (_) {
        if (mounted) {
          showSnack(
            context,
            'Chưa lưu được món không ăn được, bạn thêm lại trong tab Cá nhân nhé.',
          );
        }
      }
    }
    if (!ok || !mounted) return;
    ref
        .read(authControllerProvider.notifier)
        .updateUser(hasHealthProfile: true);
    setState(() => _result = result);
  }

  Future<void> _finish() async {
    if (_finishing) return;
    _finishing = true;
    final auth = ref.read(authControllerProvider).value;
    final needEquipment = auth is Authenticated && !auth.user.equipmentCompleted;
    if (needEquipment) {
      // Đã hỏi ngay trong luồng này nên khu Tập luyện không hỏi lại.
      ref.read(equipmentOnboardingPromptedProvider.notifier).claim();
      await Navigator.of(context).push<bool>(
        MaterialPageRoute(
          builder: (_) => const EquipmentSelectionPage(onboarding: true),
        ),
      );
    }
    if (!mounted) {
      _finishing = false;
      return;
    }
    ref.read(consentPromptedProvider.notifier).mark();
    await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => const ConsentPage(source: ConsentSource.onboarding),
      ),
    );
    if (mounted) widget.onFinished();
    _finishing = false;
  }

  @override
  Widget build(BuildContext context) {
    final draft = _draft;
    if (draft == null) {
      return const GymScaffold(body: Center(child: CircularProgressIndicator()));
    }
    final result = _result;
    if (result != null) return _ResultPage(result: result, onContinue: _finish);

    return PopScope(
      canPop: draft.step == 0,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _back();
      },
      child: GymScaffold(
        body: SafeArea(
          child: Column(
            children: [
              _Header(step: draft.step, onBack: draft.step == 0 ? null : _back),
              Expanded(
                child: SingleChildScrollView(
                  padding: const EdgeInsets.fromLTRB(20, 8, 20, 20),
                  child: _stepBody(draft),
                ),
              ),
              if (_error != null)
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  child: Text(
                    _error!,
                    key: const Key('onb-error'),
                    style: const TextStyle(color: AppColors.error),
                  ),
                ),
              Padding(
                padding: const EdgeInsets.fromLTRB(20, 8, 20, 16),
                child: Column(
                  children: [
                    if (draft.step == 10 && draft.avoidFoods.isEmpty)
                      TextButton(
                        key: const Key('onb-skip-avoid'),
                        onPressed: _busy ? null : () => _change(() => draft.step++),
                        child: const Text('Tôi ăn được mọi món'),
                      ),
                    if (draft.step == 7)
                      TextButton(
                        key: const Key('onb-skip'),
                        onPressed: _busy
                            ? null
                            : () => _change(() {
                                draft.targetWeightKg = null;
                                draft.step++;
                              }),
                        child: const Text('Bỏ qua'),
                      ),
                    BusyButton(
                      key: const Key('onb-next'),
                      busy: _busy,
                      onPressed: _canNext ? _next : null,
                      label: draft.step == _stepCount - 1
                          ? 'Hoàn tất'
                          : 'Tiếp tục',
                      icon: draft.step == _stepCount - 1
                          ? Icons.check_rounded
                          : Icons.arrow_forward_rounded,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _stepBody(OnboardingDraft d) => switch (d.step) {
    0 => _Step(
      title: 'Chúng tôi nên gọi bạn là gì?',
      child: TextField(
        key: const Key('onb-name'),
        controller: _name,
        maxLength: 100,
        textCapitalization: TextCapitalization.words,
        decoration: gymInputDecoration(context, labelText: 'Tên gọi'),
        onChanged: (_) => setState(() => _error = null),
      ),
    ),
    1 => _Step(
      title: 'Mục tiêu của bạn là gì?',
      child: _Options<FitnessGoal>(
        values: FitnessGoal.values,
        selected: d.goal,
        label: (v) => v.label,
        apiOf: (v) => v.api,
        onSelect: (v) => _change(() => d.goal = v),
      ),
    ),
    2 => _Step(
      title: 'Giới tính của bạn',
      child: _Options<Gender>(
        values: Gender.values,
        selected: d.gender,
        label: (v) => v.label,
        apiOf: (v) => v.api,
        onSelect: (v) => _change(() => d.gender = v),
      ),
    ),
    3 => _Step(
      title: 'Giới tính dùng để tính',
      subtitle:
          'Công thức tính năng lượng nghỉ (BMR) cần giới tính sinh học. VieGym '
          'không tự suy ra từ lựa chọn ở bước trước. Nếu chọn "Không muốn cung '
          'cấp", hồ sơ vẫn được lưu nhưng chưa có BMR, TDEE và mục tiêu dinh '
          'dưỡng; bạn bổ sung sau ở phần sửa hồ sơ.',
      child: _Options<CalculationSex>(
        values: CalculationSex.values,
        selected: d.calculationSex,
        label: (v) => v.label,
        apiOf: (v) => v.api,
        onSelect: (v) => _change(() => d.calculationSex = v),
      ),
    ),
    4 => _Step(
      title: 'Ngày sinh của bạn',
      subtitle: 'Dùng để tính tuổi. Mục tiêu dinh dưỡng chỉ hỗ trợ từ 18 tuổi.',
      child: OutlinedButton.icon(
        key: const Key('onb-dob'),
        style: OutlinedButton.styleFrom(minimumSize: const Size.fromHeight(54)),
        onPressed: () => _pickDob(d),
        icon: const Icon(Icons.cake_outlined),
        label: Text(
          d.dateOfBirth == null
              ? 'Chọn ngày sinh'
              : viDate(dateOnly(d.dateOfBirth!)),
        ),
      ),
    ),
    5 => _Step(
      title: 'Chiều cao của bạn',
      child: RulerPicker(
        key: const ValueKey('ruler-height'),
        min: 100,
        max: 250,
        step: 0.5,
        value: d.heightCm,
        unit: 'cm',
        onChanged: (v) => _change(() => d.heightCm = v),
      ),
    ),
    6 => _Step(
      title: 'Cân nặng hiện tại',
      child: RulerPicker(
        key: const ValueKey('ruler-weight'),
        min: 30,
        max: 300,
        step: 0.1,
        value: d.weightKg,
        unit: 'kg',
        onChanged: (v) => _change(() => d.weightKg = v),
      ),
    ),
    7 => _Step(
      title: 'Cân nặng mục tiêu',
      subtitle: 'Không bắt buộc, bạn có thể bỏ qua.',
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          RulerPicker(
            key: const ValueKey('ruler-target'),
            min: 30,
            max: 300,
            step: 0.1,
            value: d.targetWeightKg ?? d.weightKg,
            unit: 'kg',
            onChanged: (v) => _change(() => d.targetWeightKg = v),
          ),
          _TargetError(_targetError(d, d.targetWeightKg ?? d.weightKg)),
        ],
      ),
    ),
    8 => _Step(
      title: 'Mức độ hoạt động',
      child: _Options<ActivityLevel>(
        values: ActivityLevel.values,
        selected: d.activityLevel,
        label: (v) => v.label,
        hint: (v) => v.hint,
        apiOf: (v) => v.api,
        onSelect: (v) => _change(() => d.activityLevel = v),
      ),
    ),
    9 => _Step(
      title: 'Kinh nghiệm tập luyện',
      child: _Options<TrainingExperience>(
        values: TrainingExperience.values,
        selected: d.experience,
        label: (v) => v.label,
        hint: (v) => v.hint,
        apiOf: (v) => v.api,
        onSelect: (v) => _change(() => d.experience = v),
      ),
    ),
    10 => _Step(
      title: 'Món bạn không ăn được',
      subtitle:
          'Dị ứng, kiêng hoặc không thích. AI sẽ không gợi ý các món này. Có thể sửa sau trong tab Cá nhân.',
      child: FoodAvoidPicker(
        foods: d.avoidFoods,
        onChanged: (v) => _change(() => d.avoidFoods = v),
      ),
    ),
    _ => _Step(
      title: 'Xác nhận thông tin',
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _Summary(draft: d),
          _TargetError(_targetError(d, d.targetWeightKg)),
        ],
      ),
    ),
  };

  Future<void> _pickDob(OnboardingDraft d) async {
    final now = DateTime.now();
    final picked = await showDatePicker(
      context: context,
      initialDate: d.dateOfBirth ?? DateTime(now.year - 25, 1, 1),
      firstDate: DateTime(1900),
      lastDate: now,
    );
    if (picked != null) _change(() => d.dateOfBirth = dateOnly(picked));
  }
}

class _Header extends StatelessWidget {
  const _Header({required this.step, required this.onBack});

  final int step;
  final VoidCallback? onBack;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.fromLTRB(8, 8, 20, 4),
    child: Row(
      children: [
        SizedBox(
          width: 48,
          child: onBack == null
              ? null
              : IconButton(
                  key: const Key('onb-back'),
                  tooltip: 'Quay lại',
                  onPressed: onBack,
                  icon: const Icon(Icons.arrow_back_rounded),
                ),
        ),
        Expanded(
          child: ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: LinearProgressIndicator(
              key: const Key('onb-progress'),
              value: (step + 1) / _stepCount,
              minHeight: 6,
              color: AppColors.primary,
              backgroundColor: AppColors.primarySoft,
            ),
          ),
        ),
        const SizedBox(width: 12),
        Text(
          'Bước ${step + 1}/$_stepCount',
          key: const Key('onb-step-label'),
          style: Theme.of(context).textTheme.labelMedium,
        ),
        if (step == 0) const LogoutButton(),
      ],
    ),
  );
}

class _TargetError extends StatelessWidget {
  const _TargetError(this.message);

  final String? message;

  @override
  Widget build(BuildContext context) => message == null
      ? const SizedBox.shrink()
      : Padding(
          padding: const EdgeInsets.only(top: 16),
          child: Text(
            message!,
            key: const Key('onb-target-error'),
            style: const TextStyle(color: AppColors.error),
          ),
        );
}

class _Step extends StatelessWidget {
  const _Step({required this.title, required this.child, this.subtitle});

  final String title;
  final String? subtitle;
  final Widget child;

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      const SizedBox(height: 12),
      Text(
        title,
        style: Theme.of(
          context,
        ).textTheme.headlineSmall?.copyWith(fontWeight: FontWeight.w800),
      ),
      if (subtitle != null) ...[
        const SizedBox(height: 8),
        Text(
          subtitle!,
          style: Theme.of(context).textTheme.bodyMedium?.copyWith(height: 1.4),
        ),
      ],
      const SizedBox(height: 24),
      child,
    ],
  );
}

class _Options<T> extends StatelessWidget {
  const _Options({
    required this.values,
    required this.selected,
    required this.label,
    required this.apiOf,
    required this.onSelect,
    this.hint,
  });

  final List<T> values;
  final T? selected;
  final String Function(T) label;
  final String Function(T)? hint;
  final String Function(T) apiOf;
  final ValueChanged<T> onSelect;

  @override
  Widget build(BuildContext context) => Column(
    children: [
      for (final v in values)
        Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: GymCard(
            cardKey: Key('opt-${apiOf(v)}'),
            borderColor: v == selected ? AppColors.primary : null,
            color: v == selected ? AppColors.primarySurface : null,
            onTap: () => onSelect(v),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        label(v),
                        style: const TextStyle(fontWeight: FontWeight.w700),
                      ),
                      if (hint != null)
                        Text(
                          hint!(v),
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                    ],
                  ),
                ),
                if (v == selected)
                  const Icon(
                    Icons.check_circle_rounded,
                    color: AppColors.primary,
                  ),
              ],
            ),
          ),
        ),
    ],
  );
}

class _Summary extends StatelessWidget {
  const _Summary({required this.draft});

  final OnboardingDraft draft;

  @override
  Widget build(BuildContext context) {
    final rows = <(String, String)>[
      ('Tên gọi', draft.displayName ?? ''),
      ('Mục tiêu', draft.goal?.label ?? '—'),
      ('Giới tính', draft.gender?.label ?? '—'),
      ('Giới tính dùng để tính', draft.calculationSex?.label ?? '—'),
      (
        'Ngày sinh',
        draft.dateOfBirth == null ? '—' : viDate(dateOnly(draft.dateOfBirth!)),
      ),
      ('Chiều cao', '${formatViCompact(draft.heightCm, maxDecimals: 1)} cm'),
      ('Cân nặng hiện tại', '${formatViCompact(draft.weightKg, maxDecimals: 1)} kg'),
      (
        'Cân nặng mục tiêu',
        draft.targetWeightKg == null
            ? 'Không đặt'
            : '${formatViCompact(draft.targetWeightKg!, maxDecimals: 1)} kg',
      ),
      ('Mức hoạt động', draft.activityLevel?.label ?? '—'),
      ('Kinh nghiệm tập', draft.experience?.label ?? '—'),
      (
        'Món không ăn được',
        draft.avoidFoods.isEmpty ? 'Không có' : draft.avoidFoods.join(', '),
      ),
    ];
    return GymCard(
      cardKey: const Key('onb-summary'),
      child: Column(
        children: [
          for (final (k, v) in rows)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 6),
              child: Row(
                children: [
                  Expanded(child: Text(k)),
                  const SizedBox(width: 12),
                  Flexible(
                    child: Text(
                      v,
                      textAlign: TextAlign.end,
                      style: const TextStyle(fontWeight: FontWeight.w700),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

class _ResultPage extends StatelessWidget {
  const _ResultPage({required this.result, required this.onContinue});

  final HealthResult result;
  final VoidCallback onContinue;

  @override
  Widget build(BuildContext context) => GymScaffold(
    body: SafeArea(
      child: Column(
        children: [
          Expanded(
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(20),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const SizedBox(height: 16),
                  Text(
                    result.isComplete
                        ? 'Hồ sơ của bạn đã sẵn sàng'
                        : 'Đã lưu hồ sơ của bạn',
                    key: const Key('onb-result-title'),
                    style: Theme.of(context).textTheme.headlineSmall
                        ?.copyWith(fontWeight: FontWeight.w800),
                  ),
                  const SizedBox(height: 6),
                  const Text('Các chỉ số dưới đây do hệ thống VieGym tính.'),
                  const SizedBox(height: 20),
                  HealthResultView(result: result),
                ],
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 16),
            child: BusyButton(
              key: const Key('onb-finish'),
              busy: false,
              onPressed: onContinue,
              label: 'Tiếp tục',
              icon: Icons.arrow_forward_rounded,
            ),
          ),
        ],
      ),
    ),
  );
}
