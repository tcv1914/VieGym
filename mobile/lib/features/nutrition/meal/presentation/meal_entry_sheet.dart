import 'package:flutter/material.dart';

import '../../../../core/format/number_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/network/error_text.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../auth/presentation/auth_widgets.dart';
import '../../food/presentation/food_widgets.dart';
import '../data/meal_models.dart';

/// Kết quả gửi của form: null = thành công (đóng sheet); khác null = thông báo lỗi, giữ form.
typedef EntrySubmit = Future<String?> Function(
  MealType mealType,
  EntryAmount amount,
);

/// Form số lượng (tab "Phần" hoặc "Gram") + bữa, dùng cho thêm món và sửa mục.
/// [gramsPerServing] null → món không có khẩu phần theo gam: ẩn tab Gram (D2).
/// Kcal hiển thị là bản xem trước; số chính thức là của server sau khi lưu.
Future<void> showMealEntrySheet(
  BuildContext context, {
  required String title,
  required String foodName,
  required String servingLabel,
  required Nutrients perServing,
  required MealType mealType,
  double? gramsPerServing,
  EntryAmount initial = const EntryAmount.servings(1),
  required String submitLabel,
  required EntrySubmit onSubmit,
  Future<String?> Function()? onDelete,
}) => showModalBottomSheet<void>(
  context: context,
  isScrollControlled: true,
  showDragHandle: true,
  builder: (context) => MealEntrySheet(
    title: title,
    foodName: foodName,
    servingLabel: servingLabel,
    perServing: perServing,
    mealType: mealType,
    gramsPerServing: gramsPerServing,
    initial: initial,
    submitLabel: submitLabel,
    onSubmit: onSubmit,
    onDelete: onDelete,
  ),
);

class MealEntrySheet extends StatefulWidget {
  const MealEntrySheet({
    super.key,
    required this.title,
    required this.foodName,
    required this.servingLabel,
    required this.perServing,
    required this.mealType,
    this.gramsPerServing,
    this.initial = const EntryAmount.servings(1),
    required this.submitLabel,
    required this.onSubmit,
    this.onDelete,
  });

  final String title;
  final String foodName;
  final String servingLabel;
  final Nutrients perServing;
  final MealType mealType;
  final double? gramsPerServing;
  final EntryAmount initial;
  final String submitLabel;
  final EntrySubmit onSubmit;
  final Future<String?> Function()? onDelete;

  @override
  State<MealEntrySheet> createState() => _MealEntrySheetState();
}

class _MealEntrySheetState extends State<MealEntrySheet> {
  bool get _gramSupported => (widget.gramsPerServing ?? 0) > 0;
  final _portionWeight = TextEditingController();

  late bool _gramMode = _gramSupported && widget.initial.inputAmount != null;
  late final _servings = TextEditingController(
    text: formatViCompact(widget.initial.servingMultiplier ?? 1),
  );
  late final _grams = TextEditingController(
    text: widget.initial.inputAmount == null
        ? (_gramSupported ? formatViCompact(widget.gramsPerServing!) : '')
        : formatViCompact(widget.initial.inputAmount!),
  );
  late MealType _mealType = widget.mealType;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _servings.dispose();
    _grams.dispose();
    _portionWeight.dispose();
    super.dispose();
  }

  Future<void> _run(Future<String?> Function() action) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    final error = await action();
    if (!mounted) return;
    if (error == null) {
      Navigator.of(context).pop();
    } else {
      setState(() {
        _busy = false;
        _error = error;
      });
    }
  }

  EntryAmount? get _amount {
    if (_gramMode) {
      final g = parseGrams(_grams.text);
      if (g == null) return null;
      if (_gramSupported) return EntryAmount.grams(g);
      final portion = parseGrams(_portionWeight.text);
      if (portion == null || g > 20 * portion) return null;
      // Không thay đổi khẩu phần chuẩn hoặc gửi gram chưa xác minh lên API.
      final hundredths = ((g * 100).round() * 100 / (portion * 100).round())
          .round();
      return hundredths == 0 ? null : EntryAmount.servings(hundredths / 100);
    }
    final s = parseServings(_servings.text);
    return s == null ? null : EntryAmount.servings(s);
  }

  /// Hệ số khẩu phần dùng cho xem trước (gram → gram / gam mỗi khẩu phần).
  double? get _previewMultiplier {
    final a = _amount;
    if (a == null) return null;
    return a.inputAmount != null
        ? a.inputAmount! / widget.gramsPerServing!
        : a.servingMultiplier;
  }

  void _submit() {
    final amount = _amount;
    if (amount == null) return;
    _run(() => widget.onSubmit(_mealType, amount));
  }

  Future<void> _delete() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Xóa món khỏi thực đơn?'),
        content: Text(widget.foodName),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Không'),
          ),
          FilledButton(
            key: const Key('meal-delete-confirm'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Xóa'),
          ),
        ],
      ),
    );
    if (ok == true && mounted) _run(widget.onDelete!);
  }

  Widget _modeSwitch() => SegmentedButton<bool>(
    key: const Key('meal-amount-mode'),
    showSelectedIcon: false,
    segments: const [
      ButtonSegment(
        value: false,
        label: Text('Phần', key: Key('meal-tab-servings')),
      ),
      ButtonSegment(
        value: true,
        label: Text('Gram', key: Key('meal-tab-gram')),
      ),
    ],
    selected: {_gramMode},
    onSelectionChanged: _busy
        ? null
        : (v) => setState(() {
            _gramMode = v.first;
            _error = null;
          }),
  );

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return SafeArea(
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(
          20,
          4,
          20,
          20 + MediaQuery.of(context).viewInsets.bottom,
        ),
        child: ListenableBuilder(
          listenable: Listenable.merge([_servings, _grams, _portionWeight]),
          builder: (context, _) {
            final amount = _amount;
            final multiplier = _previewMultiplier;
            return Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                GymSectionHeader(
                  icon: Icons.dinner_dining_rounded,
                  title: widget.title,
                  accent: GymColors.flameOrange,
                ),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: scheme.surfaceContainerLowest,
                    borderRadius: BorderRadius.circular(14),
                    border: Border.all(
                      color: scheme.outlineVariant.withValues(alpha: 0.6),
                    ),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        widget.foodName,
                        style: const TextStyle(
                          fontWeight: FontWeight.w800,
                          fontSize: 16,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        '1 khẩu phần = ${widget.servingLabel}: '
                        '${kcalText(widget.perServing.kcal)} · '
                        'Đạm ${gramText(widget.perServing.protein)} · '
                        'Tinh bột ${gramText(widget.perServing.carbs)} · '
                        'Béo ${gramText(widget.perServing.fat)}',
                        key: const Key('meal-per-serving'),
                        style: TextStyle(
                          fontSize: 12.5,
                          color: scheme.onSurfaceVariant,
                          height: 1.35,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 14),
                if (_gramSupported) ...[
                  _modeSwitch(),
                  const SizedBox(height: 12),
                ] else ...[
                  SwitchListTile(
                    key: const Key('meal-weigh'),
                    contentPadding: EdgeInsets.zero,
                    title: const Text('Quy đổi từ khối lượng đã cân'),
                    value: _gramMode,
                    onChanged: _busy
                        ? null
                        : (v) => setState(() {
                            _gramMode = v;
                            _error = null;
                          }),
                  ),
                  if (_gramMode) ...[
                    const Text(
                      'Cân một phần chuẩn của món và lượng bạn ăn, trừ bì. Kết quả ước tính được lưu theo phần, làm tròn đến 0,01 phần.',
                    ),
                    const SizedBox(height: 12),
                    TextField(
                      key: const Key('meal-portion-weight'),
                      controller: _portionWeight,
                      enabled: !_busy,
                      keyboardType: const TextInputType.numberWithOptions(
                        decimal: true,
                      ),
                      decoration:
                          gymInputDecoration(
                            context,
                            labelText: 'Khối lượng một phần (g)',
                            prefixIcon: Icons.scale_rounded,
                          ).copyWith(
                            errorText:
                                _portionWeight.text.isNotEmpty &&
                                    parseGrams(_portionWeight.text) == null
                                ? 'Nhập 0,1–5000 g, tối đa 2 chữ số lẻ'
                                : null,
                          ),
                    ),
                    const SizedBox(height: 12),
                  ],
                ],
                if (_gramMode)
                  TextField(
                    key: const Key('meal-grams'),
                    controller: _grams,
                    enabled: !_busy,
                    keyboardType: const TextInputType.numberWithOptions(
                      decimal: true,
                    ),
                    decoration:
                        gymInputDecoration(
                          context,
                          labelText: _gramSupported
                              ? 'Khối lượng (gram)'
                              : 'Lượng bạn ăn (g)',
                          helperText: 'Từ 0,1 đến 5000 g',
                          prefixIcon: Icons.scale_rounded,
                        ).copyWith(
                          errorText:
                              parseGrams(_grams.text) == null &&
                                  _grams.text.isNotEmpty
                              ? 'Nhập từ 0,1 đến 5000 g, tối đa 2 chữ số lẻ'
                              : null,
                        ),
                  )
                else
                  TextField(
                    key: const Key('meal-servings'),
                    controller: _servings,
                    enabled: !_busy,
                    keyboardType: const TextInputType.numberWithOptions(
                      decimal: true,
                    ),
                    decoration:
                        gymInputDecoration(
                          context,
                          labelText: 'Số khẩu phần',
                          helperText: 'Ví dụ 0,5 hoặc 1,5 (tối đa 20)',
                          prefixIcon: Icons.onetwothree_rounded,
                        ).copyWith(
                          errorText: amount == null && _servings.text.isNotEmpty
                              ? 'Nhập số lớn hơn 0, tối đa 20, tối đa 2 chữ số lẻ'
                              : null,
                        ),
                  ),
                if (_gramMode &&
                    !_gramSupported &&
                    parseGrams(_grams.text) != null &&
                    parseGrams(_portionWeight.text) != null)
                  Text(
                    multiplier == null
                        ? 'Lượng ăn phải quy đổi được từ 0,01 đến 20 phần.'
                        : 'Sẽ lưu ${formatViCompact(multiplier)} phần',
                  ),
                if (_gramMode && multiplier != null && multiplier > 20)
                  Padding(
                    padding: const EdgeInsets.only(top: 6),
                    child: Text(
                      'Vượt tối đa 20 khẩu phần, hãy giảm khối lượng.',
                      key: const Key('meal-gram-too-many'),
                      style: TextStyle(color: scheme.error, fontSize: 12.5),
                    ),
                  ),
                const SizedBox(height: 12),
                DropdownButtonFormField<MealType>(
                  key: const Key('meal-type'),
                  initialValue: _mealType,
                  decoration: gymInputDecoration(
                    context,
                    labelText: 'Bữa',
                    prefixIcon: Icons.schedule_rounded,
                  ),
                  items: [
                    for (final t in MealType.values)
                      DropdownMenuItem(value: t, child: Text(t.label)),
                  ],
                  onChanged: _busy
                      ? null
                      : (t) => setState(() => _mealType = t ?? _mealType),
                ),
                const SizedBox(height: 12),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 10,
                  ),
                  decoration: BoxDecoration(
                    color: GymColors.flameOrange.withValues(alpha: 0.08),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      const Icon(
                        Icons.local_fire_department_rounded,
                        size: 18,
                        color: GymColors.flameOrange,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          multiplier == null
                              ? 'Xem trước: —'
                              : 'Xem trước: '
                                    '${kcalText(previewKcal(multiplier, widget.perServing.kcal))}',
                          key: const Key('meal-preview'),
                          style: const TextStyle(
                            fontWeight: FontWeight.w800,
                            color: GymColors.flameOrange,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                if (_error != null) ...[
                  const SizedBox(height: 12),
                  AuthNoticeBanner(
                    message: _error!,
                    textKey: const Key('meal-entry-error'),
                  ),
                ],
                const SizedBox(height: 16),
                Row(
                  children: [
                    if (widget.onDelete != null)
                      Flexible(
                        child: TextButton.icon(
                        key: const Key('meal-delete'),
                        style: TextButton.styleFrom(
                          foregroundColor: scheme.error,
                        ),
                        onPressed: _busy ? null : _delete,
                        icon: const Icon(Icons.delete_outline_rounded),
                        label: const Text('Xóa'),
                        ),
                      ),
                    const Spacer(),
                    Flexible(
                      child: FilledButton.icon(
                      key: const Key('meal-submit'),
                      style: FilledButton.styleFrom(
                        backgroundColor: GymColors.vibrantGreen,
                        foregroundColor: Colors.white,
                        minimumSize: const Size(120, 48),
                        shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(14),
                        ),
                        textStyle: const TextStyle(fontWeight: FontWeight.w700),
                      ),
                      onPressed:
                          _busy || amount == null || (multiplier ?? 0) > 20
                          ? null
                          : _submit,
                      icon: _busy
                          ? const SizedBox.square(
                              dimension: 18,
                              child: CircularProgressIndicator(
                                strokeWidth: 2,
                                color: Colors.white,
                              ),
                            )
                          : const Icon(Icons.check_rounded),
                      label: Text(widget.submitLabel),
                      ),
                    ),
                  ],
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

/// Thông điệp lỗi cho form thực đơn. Mất mạng khi đang ghi: server có thể đã lưu → nhắc
/// kiểm tra thực đơn (vừa tự tải lại) trước khi gửi lại, tránh thêm trùng (NUT-BR08).
String mealErrorText(Object error) {
  if (error is NetworkException) {
    return 'Không rõ yêu cầu đã tới máy chủ chưa. Thực đơn đã được tải lại — '
        'hãy kiểm tra trước khi gửi lại.';
  }
  if (error is ApiException) {
    return switch (error.code) {
      'FOOD_INACTIVE' => 'Món này không còn sử dụng được, hãy chọn món khác.',
      'GRAM_NOT_SUPPORTED' =>
        'Món này chưa hỗ trợ nhập theo gram. Hãy chuyển sang tab Phần.',
      'NOT_FOUND' => 'Món này không còn trong thực đơn (có thể đã bị xóa).',
      'VALIDATION_ERROR' =>
        error.fieldErrors.values.firstOrNull ?? error.message,
      _ => error.message,
    };
  }
  return friendlyError(error);
}
