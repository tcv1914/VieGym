import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/format/number_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../ai/insight/presentation/nutrition_coach_card.dart';
import '../../../../core/network/error_text.dart';
import '../../../auth/presentation/logout_button.dart';
import '../../../auth/data/auth_repository.dart';
import '../../../workout/workout_widgets.dart';
import '../../food/application/food_list_controller.dart';
import '../../food/data/food_models.dart';
import '../../food/presentation/food_detail_page.dart';
import '../../food/presentation/food_list_page.dart';
import '../../food/presentation/food_widgets.dart';
import '../application/meal_plan_controller.dart';
import '../data/meal_models.dart';
import 'meal_entry_sheet.dart';

/// Tab "Thực đơn" (UC07): chọn ngày, bốn bữa, tổng kcal/macro so với mục tiêu hiện tại.
class MealPlanPage extends ConsumerWidget {
  const MealPlanPage({super.key, this.sectionTabs});

  /// Thanh mục con khi màn là gốc của tab gộp (HomeShell); null khi mở riêng.
  final PreferredSizeWidget? sectionTabs;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(mealPlanProvider);
    final controller = ref.read(mealPlanProvider.notifier);
    return _DayRollover(child: GymScaffold(
      appBar: GymAppBar(
        sectionTabs: sectionTabs,
        eyebrow: 'NHẬT KÝ DINH DƯỠNG',
        title: 'Thực đơn',
        actions: [
          PopupMenuButton<String>(
            tooltip: 'Mẫu thực đơn',
            icon: const Icon(Icons.bookmarks_outlined),
            onSelected: (action) => _template(context, ref, state, action),
            itemBuilder: (_) => [
              PopupMenuItem(
                value: 'save',
                enabled: (state.plan?.entryCount ?? 0) > 0,
                child: const Text('Lưu thành mẫu'),
              ),
              const PopupMenuItem(value: 'apply', child: Text('Dùng mẫu')),
            ],
          ),
          const GymGlassAction(child: LogoutButton()),
        ],
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(60),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
            child: _DateBar(date: state.date),
          ),
        ),
      ),
      body: _body(context, ref, state, controller),
    ));
  }

  Future<void> _template(
    BuildContext context,
    WidgetRef ref,
    MealPlanState state,
    String action,
  ) async {
    const path = '/api/v1/meal-templates';
    final api = ref.read(authRepositoryProvider);
    String message;
    try {
      if (action == 'save') {
        final name = await showDialog<String>(
          context: context,
          builder: (_) => const _SaveTemplateDialog(),
        );
        if (name == null || !context.mounted) return;
        await api.authorizedRequest(
          'POST',
          path,
          body: {'name': name, 'sourceMealPlanId': state.plan!.id},
        );
        message = 'Đã lưu mẫu $name';
      } else {
        final data = await api.authorizedRequest('GET', path);
        if (!context.mounted) return;
        final items = data!['items'] as List;
        final id = await showDialog<String>(
          context: context,
          builder: (dialog) => SimpleDialog(
            title: Text('Thêm món vào ngày ${viDate(state.date)}'),
            children: [
              if (items.isEmpty)
                const Padding(
                  padding: EdgeInsets.all(20),
                  child: Text('Bạn chưa lưu mẫu thực đơn nào.'),
                ),
              for (final item in items)
                SimpleDialogOption(
                  onPressed: () => Navigator.pop(dialog, item['id']),
                  child: Text("${item['name']} · ${item['itemCount']} món"),
                ),
            ],
          ),
        );
        if (id == null || !context.mounted) return;
        final result = await api.authorizedRequest(
          'POST',
          '$path/$id/apply',
          body: {'targetDate': isoDate(state.date), 'mode': 'MERGE'},
        );
        if (!context.mounted) return;
        final plan = MealPlan.fromJson(
          result!['mealPlan'] as Map<String, dynamic>,
        );
        ref.read(mealPlanProvider.notifier).applySavedPlan(plan);
        final blocked = result['blockedItems'] as List;
        message = "Đã thêm ${result['appliedCount']} món";
        if (blocked.isNotEmpty) {
          message += ', bỏ qua ${blocked.length} món không còn khả dụng';
        }
      }
    } catch (e) {
      message = friendlyError(
        e,
        fallback: 'Không thể xử lý mẫu thực đơn. Vui lòng thử lại.',
      );
    }
    if (context.mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text(message)));
    }
  }

  Widget _body(
    BuildContext context,
    WidgetRef ref,
    MealPlanState state,
    MealPlanController controller,
  ) {
    final plan = state.plan;
    if (plan == null) {
      if (state.loading) {
        return const Center(child: CircularProgressIndicator());
      }
      return ErrorRetry(
        error: state.error ?? 'Không tải được thực đơn',
        onRetry: controller.refresh,
      );
    }
    final writable = controller.canWrite(plan.date);
    return RefreshIndicator(
      color: GymColors.vibrantGreen,
      onRefresh: controller.refresh,
      child: SingleChildScrollView(
        key: const Key('meal-plan-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(16, 10, 16, 32),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (state.loading)
              const Padding(
                padding: EdgeInsets.only(bottom: 10),
                child: LinearProgressIndicator(minHeight: 3),
              ),
            if (state.error != null)
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Card(
                  color: Theme.of(context).colorScheme.errorContainer,
                  child: ListTile(
                    title: Text(friendlyError(state.error)),
                    trailing: TextButton(
                      onPressed: controller.refresh,
                      child: const Text('Thử lại'),
                    ),
                  ),
                ),
              ),
            NutritionCoachCard(plan: plan),
            _TotalsCard(plan: plan),
            const SizedBox(height: 8),
            if (!writable)
              const Padding(
                padding: EdgeInsets.only(bottom: 8),
                child: GymPill(
                  icon: Icons.lock_clock_outlined,
                  color: GymColors.carbsAmber,
                  label: 'Chỉ lập thực đơn tối đa 7 ngày tới.',
                ),
              ),
            for (final type in MealType.values)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: _MealSection(
                  plan: plan,
                  type: type,
                  writable: writable,
                  onAdd: () => _addFood(context, ref, plan.date, type),
                  onEdit: (entry) => _editEntry(context, ref, entry),
                  onOpenFood: (entry) => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => FoodDetailPage(
                        id: entry.foodId,
                        title: entry.foodName,
                      ),
                    ),
                  ),
                  onToggleEntry: (entry, eaten) => _eatenGuard(
                    context,
                    controller,
                    () => controller.setEntryEaten(entry, eaten),
                  ),
                  onToggleMeal: (eaten) => _eatenGuard(
                    context,
                    controller,
                    () => controller.setMealEaten(type, eaten),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }

  Future<void> _addFood(
    BuildContext context,
    WidgetRef ref,
    DateTime date,
    MealType type,
  ) async {
    final food = await Navigator.of(context).push<FoodSummary>(
      MaterialPageRoute(builder: (_) => const MealFoodPickerPage()),
    );
    if (food == null || !context.mounted) return;
    final controller = ref.read(mealPlanProvider.notifier);
    await showMealEntrySheet(
      context,
      title: 'Thêm vào ${viDate(date)}',
      foodName: food.name,
      servingLabel: servingText(food),
      perServing: Nutrients(
        kcal: food.kcal,
        protein: food.protein,
        carbs: food.carbs,
        fat: food.fat,
      ),
      mealType: type,
      gramsPerServing: food.gramsPerServing,
      submitLabel: 'Thêm',
      onSubmit: (mealType, amount) => _guard(
        controller,
        () => controller.add(
          date: date,
          mealType: mealType,
          foodId: food.id,
          amount: amount,
        ),
      ),
    );
  }

  Future<void> _editEntry(
    BuildContext context,
    WidgetRef ref,
    MealEntry entry,
  ) {
    final controller = ref.read(mealPlanProvider.notifier);
    // Món nhập gram nhưng không còn khẩu phần theo gam: sửa theo phần với hệ số đã lưu.
    final original = entry.enteredByGram && entry.gramsPerServing != null
        ? EntryAmount.grams(entry.inputAmount!)
        : EntryAmount.servings(entry.servingMultiplier);
    return showMealEntrySheet(
      context,
      title: 'Sửa món',
      foodName: entry.foodName,
      servingLabel: entryServingText(entry),
      perServing: entry.perServing,
      mealType: entry.mealType,
      gramsPerServing: entry.gramsPerServing,
      initial: original,
      submitLabel: 'Lưu',
      onSubmit: (mealType, amount) => _guard(
        controller,
        () => controller.updateEntry(
          entry,
          mealType: mealType == entry.mealType ? null : mealType,
          amount: amount == original ? null : amount,
        ),
        unchanged: mealType == entry.mealType && amount == original,
      ),
      onDelete: () => _guard(controller, () => controller.deleteEntry(entry)),
    );
  }

  /// Cập nhật lạc quan đã được trả lại khi lỗi; chỉ cần báo (docs/47 §A4).
  static Future<void> _eatenGuard(
    BuildContext context,
    MealPlanController controller,
    Future<void> Function() action,
  ) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      await action();
    } catch (e) {
      if (e is NetworkException ||
          (e is ApiException && e.code == 'NOT_FOUND')) {
        controller.refresh();
      }
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            e is ApiException && e.code == 'NOT_FOUND'
                ? 'Món này không còn trong thực đơn, đã tải lại thực đơn.'
                : friendlyError(
                    e,
                    fallback: 'Chưa cập nhật được trạng thái đã ăn.',
                  ),
          ),
        ),
      );
    }
  }

  static Future<String?> _guard(
    MealPlanController controller,
    Future<void> Function() action, {
    bool unchanged = false,
  }) async {
    if (unchanged) return null;
    try {
      await action();
      return null;
    } catch (e) {
      if (e is NetworkException ||
          (e is ApiException && e.code == 'NOT_FOUND')) {
        controller.refresh();
      }
      return mealErrorText(e);
    }
  }
}

class _DateBar extends ConsumerWidget {
  const _DateBar({required this.date});

  final DateTime date;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final controller = ref.read(mealPlanProvider.notifier);
    final now = today();
    final last = addDays(now, maxDaysAhead);
    final label = date == now
        ? 'Hôm nay, ${viDate(date)}'
        : '${viWeekday(date)}, ${viDate(date)}';

    return Container(
      constraints: const BoxConstraints(minHeight: 42),
      padding: const EdgeInsets.symmetric(horizontal: 4),
      decoration: BoxDecoration(
        color: Colors.black.withValues(alpha: 0.22),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: Colors.white.withValues(alpha: 0.14)),
      ),
      child: Row(
        children: [
          IconButton(
            key: const Key('meal-prev-day'),
            tooltip: 'Ngày trước',
            onPressed: date.isAfter(firstPlanDate)
                ? () => controller.setDate(addDays(date, -1))
                : null,
            icon: Icon(
              Icons.chevron_left_rounded,
              color: date.isAfter(firstPlanDate)
                  ? Colors.white
                  : Colors.white.withValues(alpha: 0.35),
            ),
          ),
          Expanded(
            child: TextButton.icon(
              key: const Key('meal-pick-date'),
              style: TextButton.styleFrom(
                foregroundColor: Colors.white,
                padding: const EdgeInsets.symmetric(horizontal: 6),
              ),
              onPressed: () async {
                final picked = await showDatePicker(
                  context: context,
                  initialDate: date.isAfter(last) ? last : date,
                  firstDate: firstPlanDate,
                  lastDate: last,
                  helpText: 'Chọn ngày',
                );
                if (picked != null) controller.setDate(picked);
              },
              icon: const Icon(
                Icons.calendar_today_rounded,
                size: 15,
                color: GymColors.accentLime,
              ),
              label: Text(
                label,
                key: const Key('meal-date'),
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(
                  color: Colors.white,
                  fontWeight: FontWeight.w700,
                  fontSize: 13.5,
                ),
              ),
            ),
          ),
          IconButton(
            key: const Key('meal-next-day'),
            tooltip: 'Ngày sau',
            onPressed: date.isBefore(last)
                ? () => controller.setDate(addDays(date, 1))
                : null,
            icon: Icon(
              Icons.chevron_right_rounded,
              color: date.isBefore(last)
                  ? Colors.white
                  : Colors.white.withValues(alpha: 0.35),
            ),
          ),
          if (date != now)
            Padding(
              padding: const EdgeInsets.only(right: 4),
              child: TextButton(
                key: const Key('meal-today'),
                style: TextButton.styleFrom(
                  backgroundColor: GymColors.accentLime,
                  foregroundColor: GymColors.heroDark,
                  padding: const EdgeInsets.symmetric(horizontal: 10),
                  minimumSize: const Size(0, 36),
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(10),
                  ),
                  textStyle: const TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                onPressed: () => controller.setDate(now),
                child: const Text('Hôm nay'),
              ),
            ),
        ],
      ),
    );
  }
}

/// Đỏ-cam cho vượt mục tiêu (cảnh báo, không chặn); giữ nền sáng và màu chủ đạo xanh.
const _overColor = Color(0xFFE5532D);

class _TotalsCard extends StatelessWidget {
  const _TotalsCard({required this.plan});

  final MealPlan plan;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final t = plan.consumed;
    final target = plan.target;
    final remaining = plan.remaining;
    final isOver = remaining != null && remaining.kcal < 0;

    return GymCard(
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const GymSectionHeader(
            icon: Icons.local_fire_department_rounded,
            title: 'Tổng kết năng lượng ngày',
            accent: GymColors.flameOrange,
          ),
          if (plan.warnings.isNotEmpty) ...[
            const SizedBox(height: 8),
            _WarningBanner(warnings: plan.warnings),
          ],
          const SizedBox(height: 8),
          Text(
            target == null
                ? 'Tổng ${kcalText(t.kcal)}'
                : 'Tổng ${kcalText(t.kcal)} / Mục tiêu ${kcalText(target.kcal)}',
            key: const Key('meal-total-kcal'),
            style: theme.textTheme.titleLarge?.copyWith(
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: 2),
          Text(
            'Đã ăn ${kcalText(plan.eaten.kcal)}',
            key: const Key('meal-eaten-kcal'),
            style: TextStyle(
              fontWeight: FontWeight.w700,
              color: GymColors.heroMid,
            ),
          ),
          if (target != null && remaining != null) ...[
            const SizedBox(height: 8),
            _bar(scheme, t.kcal, target.kcal, GymColors.vibrantGreen, 8),
            const SizedBox(height: 6),
            Text(
              isOver
                  ? 'Vượt ${kcalText(-remaining.kcal)} so với mục tiêu'
                  : 'Còn lại ${kcalText(remaining.kcal)}',
              key: const Key('meal-remaining'),
              style: TextStyle(
                fontWeight: FontWeight.w700,
                color: isOver ? _overColor : GymColors.heroMid,
              ),
            ),
          ],
          const SizedBox(height: 8),
          _macro(
            scheme,
            'Đạm',
            't-protein',
            t.protein,
            target?.protein,
            remaining?.protein,
            GymColors.proteinBlue,
          ),
          const SizedBox(height: 6),
          _macro(
            scheme,
            'Tinh bột',
            't-carbs',
            t.carbs,
            target?.carbs,
            remaining?.carbs,
            GymColors.carbsAmber,
          ),
          const SizedBox(height: 6),
          _macro(
            scheme,
            'Béo',
            't-fat',
            t.fat,
            target?.fat,
            remaining?.fat,
            GymColors.fatRose,
          ),
          const SizedBox(height: 6),
          Text(
            target == null
                ? 'Chưa có mục tiêu để so sánh. Hãy hoàn thiện hồ sơ ở tab Sức khỏe.'
                : plan.isSnapshot
                ? 'Theo mục tiêu đã lưu của ngày này.'
                : 'So với mục tiêu hiện tại.',
            key: const Key('meal-target-note'),
            style: theme.textTheme.bodySmall?.copyWith(
              color: scheme.onSurfaceVariant,
            ),
          ),
        ],
      ),
    );
  }

  Widget _bar(
    ColorScheme scheme,
    double value,
    double target,
    Color color,
    double height,
  ) => ClipRRect(
    borderRadius: BorderRadius.circular(8),
    child: LinearProgressIndicator(
      minHeight: height,
      value: target <= 0 ? 0.0 : (value / target).clamp(0, 1).toDouble(),
      backgroundColor: scheme.outlineVariant.withValues(alpha: 0.4),
      color: target > 0 && value > target ? _overColor : color,
    ),
  );

  Widget _macro(
    ColorScheme scheme,
    String label,
    String id,
    double eaten,
    double? target,
    double? remaining,
    Color dot,
  ) {
    final over = remaining != null && remaining < 0;
    return Column(
      key: Key('meal-macro-$id'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Container(
              width: 8,
              height: 8,
              decoration: BoxDecoration(color: dot, shape: BoxShape.circle),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: Text(
                label,
                style: const TextStyle(fontWeight: FontWeight.w600),
              ),
            ),
            const SizedBox(width: 6),
            Flexible(
              child: Text(
                target == null
                    ? gramText(eaten)
                    : '${gramText(eaten)} / ${gramText(target)}',
                textAlign: TextAlign.end,
                style: TextStyle(
                  fontWeight: FontWeight.w700,
                  color: over ? _overColor : null,
                ),
              ),
            ),
          ],
        ),
        if (target != null && remaining != null) ...[
          const SizedBox(height: 3),
          _bar(scheme, eaten, target, dot, 5),
          const SizedBox(height: 2),
          Text(
            over
                ? 'Vượt ${gramText(-remaining)}'
                : 'Còn ${gramText(remaining)}',
            key: Key('meal-macro-remaining-$id'),
            style: TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: over ? _overColor : scheme.onSurfaceVariant,
            ),
          ),
        ],
      ],
    );
  }
}

/// Cảnh báo vượt mục tiêu: chỉ thông tin, không chặn việc ghi.
class _WarningBanner extends StatelessWidget {
  const _WarningBanner({required this.warnings});

  final List<MealWarning> warnings;

  @override
  Widget build(BuildContext context) => Container(
    key: const Key('meal-warning-banner'),
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
    decoration: BoxDecoration(
      color: _overColor.withValues(alpha: 0.1),
      borderRadius: BorderRadius.circular(12),
      border: Border.all(color: _overColor.withValues(alpha: 0.4)),
    ),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(Icons.warning_amber_rounded, size: 20, color: _overColor),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (final w in warnings)
                Text(
                  w.text,
                  style: const TextStyle(
                    fontWeight: FontWeight.w700,
                    color: _overColor,
                  ),
                ),
              const SizedBox(height: 2),
              Text(
                'Chỉ là cảnh báo, bạn vẫn có thể lưu món.',
                style: TextStyle(
                  fontSize: 12,
                  color: Theme.of(context).colorScheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
        ),
      ],
    ),
  );
}

class _MealSection extends StatelessWidget {
  const _MealSection({
    required this.plan,
    required this.type,
    required this.writable,
    required this.onAdd,
    required this.onEdit,
    required this.onOpenFood,
    required this.onToggleEntry,
    required this.onToggleMeal,
  });

  final MealPlan plan;
  final MealType type;
  final bool writable;
  final VoidCallback onAdd;
  final ValueChanged<MealEntry> onEdit;
  final ValueChanged<MealEntry> onOpenFood;
  final void Function(MealEntry entry, bool eaten) onToggleEntry;
  final ValueChanged<bool> onToggleMeal;

  IconData _mealIcon(MealType t) => switch (t) {
    MealType.breakfast => Icons.wb_sunny_outlined,
    MealType.lunch => Icons.lunch_dining_rounded,
    MealType.dinner => Icons.nights_stay_outlined,
    MealType.snack => Icons.cookie_outlined,
  };

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final entries = plan.meals[type] ?? const [];
    final total = plan.mealTotal(type);
    // Chỉ tích được hôm nay và ngày đã qua (docs/47 §A2).
    final canEat = !plan.date.isAfter(today());
    final allEaten = entries.isNotEmpty && entries.every((e) => e.eaten);

    return GymCard(
      cardKey: Key('meal-section-${type.code}'),
      padding: const EdgeInsets.fromLTRB(14, 8, 10, 8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 36,
                height: 36,
                decoration: BoxDecoration(
                  color: GymColors.vibrantGreen.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Icon(
                  _mealIcon(type),
                  color: GymColors.vibrantGreen,
                  size: 19,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      type.label,
                      style: Theme.of(context).textTheme.titleMedium
                          ?.copyWith(fontWeight: FontWeight.w800),
                    ),
                    Text(
                      kcalText(total.kcal),
                      style: TextStyle(
                        fontSize: 12.5,
                        fontWeight: FontWeight.w600,
                        color: scheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ),
              ),
              FilledButton.tonalIcon(
                key: Key('meal-add-${type.code}'),
                style: FilledButton.styleFrom(
                  minimumSize: const Size(0, 48),
                  padding: const EdgeInsets.symmetric(horizontal: 12),
                  backgroundColor: GymColors.vibrantGreen.withValues(
                    alpha: 0.14,
                  ),
                  foregroundColor: GymColors.heroMid,
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(10),
                  ),
                  textStyle: const TextStyle(
                    fontWeight: FontWeight.w700,
                    fontSize: 13,
                  ),
                ),
                onPressed: writable ? onAdd : null,
                icon: const Icon(Icons.add_rounded, size: 17),
                label: const Text('Thêm món'),
              ),
            ],
          ),
          if (canEat && entries.isNotEmpty)
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton(
                key: Key('meal-eat-all-${type.code}'),
                style: TextButton.styleFrom(
                  foregroundColor: GymColors.heroMid,
                  minimumSize: const Size(48, 48),
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                ),
                onPressed: () => onToggleMeal(!allEaten),
                child: Text(allEaten ? 'Bỏ đánh dấu' : 'Đã ăn cả bữa'),
              ),
            ),
          if (entries.isEmpty)
            Padding(
              padding: const EdgeInsets.only(top: 10, bottom: 2),
              child: Text(
                'Chưa có món',
                style: TextStyle(color: scheme.onSurfaceVariant, fontSize: 13),
              ),
            )
          else ...[
            const SizedBox(height: 8),
            const Divider(height: 1),
          ],
          for (final e in entries)
            _EntryRow(
              entry: e,
              canEat: canEat,
              onToggle: (v) => onToggleEntry(e, v),
              onEdit: () => onEdit(e),
              onOpen: () => onOpenFood(e),
            ),
        ],
      ),
    );
  }
}

/// Một món trong bữa: tích đã ăn, ảnh, thông tin; bấm dòng mở chi tiết món, icon bút để sửa.
class _EntryRow extends StatelessWidget {
  const _EntryRow({
    required this.entry,
    required this.canEat,
    required this.onToggle,
    required this.onEdit,
    required this.onOpen,
  });

  final MealEntry entry;
  final bool canEat;
  final ValueChanged<bool> onToggle;
  final VoidCallback onEdit;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final e = entry;
    final scheme = Theme.of(context).colorScheme;
    return InkWell(
      key: Key('meal-entry-${e.id}'),
      borderRadius: BorderRadius.circular(12),
      onTap: onOpen,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 6),
        child: Row(
          children: [
            Tooltip(
              message: canEat
                  ? (e.eaten ? 'Bỏ đánh dấu đã ăn' : 'Đánh dấu đã ăn')
                  : 'Chỉ đánh dấu đã ăn cho hôm nay hoặc ngày đã qua',
              child: Checkbox(
                key: Key('meal-eaten-${e.id}'),
                value: e.eaten,
                activeColor: GymColors.vibrantGreen,
                onChanged: canEat ? (v) => onToggle(v ?? false) : null,
              ),
            ),
            FoodImage(url: e.imageUrl, size: 52),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    e.foodName,
                    style: const TextStyle(
                      fontWeight: FontWeight.w700,
                      fontSize: 14.5,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    '${entryAmountText(e)}\n'
                    'Đạm ${gramText(e.nutrition.protein)} · Tinh bột ${gramText(e.nutrition.carbs)} · '
                    'Béo ${gramText(e.nutrition.fat)}',
                    style: TextStyle(
                      color: scheme.onSurfaceVariant,
                      fontSize: 12.5,
                      height: 1.3,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 6),
            Column(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                IconButton(
                  key: Key('meal-edit-${e.id}'),
                  tooltip: 'Sửa món',
                  icon: const Icon(
                    Icons.edit_outlined,
                    size: 20,
                    color: GymColors.heroMid,
                  ),
                  onPressed: onEdit,
                ),
                GymPill(
                  label: kcalText(e.nutrition.kcal),
                  color: GymColors.flameOrange,
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// "1 khẩu phần (350 g)" / "1 khẩu phần".
String entryServingText(MealEntry e) {
  final size = e.servingSize;
  if (size == null || e.servingUnit == null) return '1 khẩu phần';
  return '1 khẩu phần (${formatViCompact(size)} ${e.servingUnit})';
}

/// "150 g" khi nhập gram, ngược lại "1,5 × 1 khẩu phần (350 g)".
String entryAmountText(MealEntry e) => e.enteredByGram
    ? '${formatViCompact(e.inputAmount!)} g'
    : '${formatViCompact(e.servingMultiplier)} × ${entryServingText(e)}';

/// Tìm món ngày 9 ở chế độ chọn, với trạng thái tìm kiếm riêng (không đổi từ khóa của tab Món ăn).
class MealFoodPickerPage extends StatelessWidget {
  const MealFoodPickerPage({super.key});

  @override
  Widget build(BuildContext context) => ProviderScope(
    overrides: [
      foodListProvider.overrideWith(FoodListController.new),
      favoriteFoodListProvider.overrideWith(
        () => FoodListController(favoritesOnly: true),
      ),
    ],
    child: FoodListPage(
      title: 'Chọn món',
      onPick: (food) => Navigator.of(context).pop(food),
    ),
  );
}

/// Hộp thoại đặt tên mẫu thực đơn; nút Lưu chỉ bật khi có tên.
class _SaveTemplateDialog extends StatefulWidget {
  const _SaveTemplateDialog();

  @override
  State<_SaveTemplateDialog> createState() => _SaveTemplateDialogState();
}

class _SaveTemplateDialogState extends State<_SaveTemplateDialog> {
  final _name = TextEditingController();

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final value = _name.text.trim();
    return AlertDialog(
      title: const Text('Lưu thực đơn'),
      content: TextField(
        controller: _name,
        autofocus: true,
        maxLength: 160,
        decoration: const InputDecoration(labelText: 'Tên mẫu'),
        onChanged: (_) => setState(() {}),
        onSubmitted: (_) {
          if (value.isNotEmpty) Navigator.pop(context, value);
        },
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('Hủy'),
        ),
        FilledButton(
          onPressed: value.isEmpty ? null : () => Navigator.pop(context, value),
          child: const Text('Lưu'),
        ),
      ],
    );
  }
}

/// Khi app quay lại mà đã sang ngày mới: "Hôm nay" và thực đơn đang xem cập nhật theo.
class _DayRollover extends ConsumerStatefulWidget {
  const _DayRollover({required this.child});

  final Widget child;

  @override
  ConsumerState<_DayRollover> createState() => _DayRolloverState();
}

class _DayRolloverState extends ConsumerState<_DayRollover> {
  late DateTime _day = today();
  AppLifecycleListener? _listener;

  void _check() {
    if (!mounted) return;
    final now = today();
    if (now == _day) return;
    final previous = _day;
    _day = now;
    final state = ref.read(mealPlanProvider);
    if (state.date == previous) {
      ref.read(mealPlanProvider.notifier).setDate(now);
    } else {
      setState(() {});
    }
  }

  @override
  void initState() {
    super.initState();
    _listener = AppLifecycleListener(onResume: _check);
  }

  @override
  void dispose() {
    _listener?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
