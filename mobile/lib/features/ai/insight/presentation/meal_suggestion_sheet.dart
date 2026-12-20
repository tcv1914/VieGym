import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../workout/workout_widgets.dart';
import '../../../nutrition/meal/application/meal_plan_controller.dart';
import '../../../nutrition/meal/data/meal_models.dart';
import '../../data/ai_models.dart';
import '../data/insight_api.dart';
import '../data/insight_models.dart';
import 'insight_errors.dart';

/// Mở hộp gợi ý thực đơn cho ngày của [plan]. Trả true khi đã áp dụng.
Future<bool?> showMealSuggestionSheet(BuildContext context, MealPlan plan) =>
    showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => MealSuggestionSheet(plan: plan),
    );

enum _Phase { form, loading, preview, error }

String _kcal(double v) => v.round().toString();
String _g(double v) => '${v.round()} g';

class MealSuggestionSheet extends ConsumerStatefulWidget {
  const MealSuggestionSheet({super.key, required this.plan});

  final MealPlan plan;

  @override
  ConsumerState<MealSuggestionSheet> createState() =>
      _MealSuggestionSheetState();
}

class _MealSuggestionSheetState extends ConsumerState<MealSuggestionSheet> {
  int _mealsPerDay = 3;
  late final Set<MealType> _selected = {
    for (final t in const [MealType.breakfast, MealType.lunch, MealType.dinner])
      if (widget.plan.meals[t]?.isEmpty ?? true) t,
  };
  final _avoid = TextEditingController();

  _Phase _phase = _Phase.form;
  MealSuggestion? _result;
  String? _error;
  bool _applying = false;
  String? _applyError;
  bool _alreadyApplied = false;

  String? _requestId;
  String? _requestSig;

  @override
  void dispose() {
    _avoid.dispose();
    super.dispose();
  }

  /// null = cả ngày theo số bữa. Chọn đủ các bữa của ngày cũng coi là cả ngày.
  List<MealType>? get _mealTypes {
    final full = {
      MealType.breakfast,
      MealType.lunch,
      MealType.dinner,
      if (_mealsPerDay == 4) MealType.snack,
    };
    final sel = _selected.where(full.contains).toSet();
    if (sel.isEmpty || (sel.length == full.length)) return null;
    return [
      for (final t in MealType.values)
        if (sel.contains(t)) t,
    ];
  }

  Future<void> _submit({bool regenerate = false}) async {
    final types = _mealTypes;
    final avoid = _avoid.text.trim();
    final sig = '${types?.map((t) => t.code).join(',')}|$_mealsPerDay|$avoid';
    if (regenerate || _requestId == null || _requestSig != sig) {
      _requestId = newRequestId();
      _requestSig = sig;
    }
    setState(() {
      _phase = _Phase.loading;
      _error = null;
      _applyError = null;
    });
    try {
      final result = await ref
          .read(insightApiProvider)
          .suggestMeal(
            date: widget.plan.date,
            mealTypes: types,
            mealsPerDay: _mealsPerDay,
            avoid: avoid,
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

  Future<void> _apply() async {
    final r = _result!;
    setState(() {
      _applying = true;
      _applyError = null;
    });
    final controller = ref.read(mealPlanProvider.notifier);
    try {
      final plan = await ref.read(insightApiProvider).applyMealSuggestion(r.id);
      controller.applySavedPlan(plan);
      if (!mounted) return;
      showSnack(context, 'Đã thêm gợi ý vào thực đơn');
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      final already =
          e is ApiException && e.code == 'SUGGESTION_ALREADY_APPLIED';
      // Đã áp dụng (có thể từ lần gửi trước bị mất phản hồi): tải lại để thực đơn khớp server.
      if (already || e is NetworkException) controller.refresh();
      setState(() {
        _applying = false;
        _alreadyApplied = already;
        _applyError = e is NetworkException
            ? 'Không rõ yêu cầu đã tới máy chủ chưa. Thực đơn đã được tải lại, '
                  'hãy kiểm tra trước khi áp dụng lại.'
            : insightErrorText(e);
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
            _Phase.error => _errorView(),
          },
        ),
      ),
    );
  }

  Widget _form(BuildContext context) {
    final types = [
      MealType.breakfast,
      MealType.lunch,
      MealType.dinner,
      if (_mealsPerDay == 4) MealType.snack,
    ];
    return SingleChildScrollView(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            'AI gợi ý thực đơn · ${viDate(widget.plan.date)}',
            style: Theme.of(context).textTheme.titleLarge
                ?.copyWith(fontWeight: FontWeight.w800),
          ),
          const Padding(
            padding: EdgeInsets.only(top: 12, bottom: 6),
            child: Text(
              'Số bữa mỗi ngày',
              style: TextStyle(fontWeight: FontWeight.w800),
            ),
          ),
          Wrap(
            spacing: 8,
            children: [
              for (final n in const [3, 4])
                ChoiceChip(
                  key: Key('meals-$n'),
                  label: Text('$n bữa'),
                  selected: _mealsPerDay == n,
                  onSelected: (_) => setState(() {
                    _mealsPerDay = n;
                    // Đang chọn đủ ba bữa chính thì bữa phụ đi theo số bữa.
                    final main = {
                      MealType.breakfast,
                      MealType.lunch,
                      MealType.dinner,
                    };
                    if (n == 4 && _selected.containsAll(main)) {
                      _selected.add(MealType.snack);
                    } else if (n == 3) {
                      _selected.remove(MealType.snack);
                    }
                  }),
                ),
            ],
          ),
          const Padding(
            padding: EdgeInsets.only(top: 12, bottom: 6),
            child: Text(
              'Gợi ý cho bữa nào (bỏ trống = cả ngày)',
              style: TextStyle(fontWeight: FontWeight.w800),
            ),
          ),
          Wrap(
            spacing: 8,
            children: [
              for (final t in types)
                FilterChip(
                  key: Key('type-${t.code}'),
                  label: Text(t.label),
                  selected: _selected.contains(t),
                  onSelected: (v) => setState(
                    () => v ? _selected.add(t) : _selected.remove(t),
                  ),
                ),
            ],
          ),
          const SizedBox(height: 12),
          TextField(
            key: const Key('meal-avoid'),
            controller: _avoid,
            maxLength: 200,
            decoration: gymInputDecoration(
              context,
              labelText: 'Món không ăn (tùy chọn)',
              hintText: 'Ví dụ: hải sản, đậu phộng',
            ),
          ),
          const SizedBox(height: 8),
          FilledButton.icon(
            key: const Key('meal-suggest-submit'),
            onPressed: _submit,
            icon: const Icon(Icons.auto_awesome_rounded, size: 18),
            label: const Text('Gợi ý thực đơn'),
          ),
          const SizedBox(height: 6),
          Text(
            'AI có thể mất 10–30 giây. Thực đơn chỉ thay đổi khi bạn bấm "Áp dụng".',
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }

  Widget _loading() => const Padding(
    padding: EdgeInsets.symmetric(vertical: 40),
    child: Column(
      key: Key('meal-suggest-loading'),
      mainAxisSize: MainAxisSize.min,
      children: [
        CircularProgressIndicator(),
        SizedBox(height: 16),
        Text(
          'AI đang soạn thực đơn, có thể mất 10–30 giây. Vui lòng chờ...',
          textAlign: TextAlign.center,
        ),
      ],
    ),
  );

  Widget _errorView() => Padding(
    padding: const EdgeInsets.symmetric(vertical: 24),
    child: Column(
      key: const Key('meal-suggest-error'),
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(_error ?? '', textAlign: TextAlign.center),
        const SizedBox(height: 16),
        FilledButton(
          key: const Key('meal-suggest-retry'),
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
    final t = r.totals;
    final target = r.target;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Flexible(
          child: ListView(
            shrinkWrap: true,
            children: [
              Text(
                'Thực đơn gợi ý · ${viDate(r.date)}',
                style: Theme.of(context).textTheme.titleLarge
                    ?.copyWith(fontWeight: FontWeight.w800),
              ),
              if (r.rationale != null && r.rationale!.isNotEmpty)
                Padding(
                  padding: const EdgeInsets.only(top: 6),
                  child: Text(r.rationale!),
                ),
              for (final meal in r.meals) ...[
                Padding(
                  padding: const EdgeInsets.only(top: 14, bottom: 4),
                  child: Text(
                    '${MealType.fromCode(meal.mealType).label} · ${_kcal(meal.kcal)} kcal',
                    style: const TextStyle(fontWeight: FontWeight.w800),
                  ),
                ),
                for (final i in meal.items)
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    leading: _FoodThumb(url: i.imageUrl),
                    title: Text(i.foodName),
                    subtitle: Text(
                      '${formatServings(i.servings)} khẩu phần · ${_kcal(i.kcal)} kcal',
                    ),
                  ),
              ],
              const SizedBox(height: 12),
              Container(
                key: const Key('meal-suggest-totals'),
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: GymColors.vibrantGreen.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: Text(
                  'Tổng: ${_kcal(t.kcal)}'
                  '${target == null ? '' : ' / ${_kcal(target.kcal)}'} kcal\n'
                  'Đạm ${_g(t.protein)} · Tinh bột ${_g(t.carbs)} · '
                  'Béo ${_g(t.fat)}'
                  '${target == null ? '' : '\nMục tiêu: đạm ${_g(target.protein)} · tinh bột ${_g(target.carbs)} · béo ${_g(target.fat)}'}',
                  style: const TextStyle(fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
        ),
        if (_applyError != null)
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(
              _applyError!,
              key: const Key('meal-apply-error'),
              style: TextStyle(color: Theme.of(context).colorScheme.error),
            ),
          ),
        const SizedBox(height: 10),
        if (_alreadyApplied)
          FilledButton(
            key: const Key('meal-suggest-close'),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Đóng'),
          )
        else
          BusyButton(
            key: const Key('meal-suggest-apply'),
            busy: _applying,
            onPressed: _apply,
            icon: Icons.check_rounded,
            label: 'Áp dụng',
          ),
        TextButton.icon(
          key: const Key('meal-suggest-regenerate'),
          onPressed: r.suggestionsLeft != 0 && !_applying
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

String formatServings(double v) => formatViCompact(v);

class _FoodThumb extends StatelessWidget {
  const _FoodThumb({this.url});

  final String? url;

  @override
  Widget build(BuildContext context) {
    final placeholder = Container(
      width: 44,
      height: 44,
      decoration: BoxDecoration(
        color: GymColors.vibrantGreen.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(12),
      ),
      child: const Icon(
        Icons.restaurant_rounded,
        color: GymColors.vibrantGreen,
      ),
    );
    final src = url;
    if (src == null || src.isEmpty) return placeholder;
    return ClipRRect(
      borderRadius: BorderRadius.circular(12),
      child: Image.network(
        src,
        width: 44,
        height: 44,
        fit: BoxFit.cover,
        cacheWidth: 132,
        errorBuilder: (context, error, stackTrace) => placeholder,
      ),
    );
  }
}
