import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_radius.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/gym_ui.dart';
import '../../workout/workout_widgets.dart';
import '../application/equipment_preferences.dart';
import '../application/exercise_list_controller.dart';
import '../data/catalog_models.dart';
import '../data/exercise_api.dart';

/// Chọn thiết bị tập luyện (UAT bước 8): 3 gói chọn nhanh + bật/tắt từng thiết bị, lưu bằng
/// `PUT /preferences/equipment`. [onboarding]: mở tự động lần đầu, có nút "Bỏ qua".
/// Trả `true` khi đã lưu.
class EquipmentSelectionPage extends ConsumerStatefulWidget {
  const EquipmentSelectionPage({super.key, this.onboarding = false});

  final bool onboarding;

  @override
  ConsumerState<EquipmentSelectionPage> createState() =>
      _EquipmentSelectionPageState();
}

class _EquipmentSelectionPageState
    extends ConsumerState<EquipmentSelectionPage> {
  Set<String>? _selected;
  bool _saving = false;

  Future<void> _save() async {
    final ids = _selected ?? const <String>{};
    setState(() => _saving = true);
    try {
      await ref.read(exerciseApiProvider).saveEquipmentPreferences(ids);
      if (!mounted) return;
      ref.invalidate(equipmentPreferencesProvider);
      // Kết quả "Phù hợp thiết bị của tôi" và thứ tự gợi ý đổi theo lựa chọn mới.
      ref.invalidate(exerciseListProvider);
      showSnack(context, 'Đã lưu thiết bị tập luyện.');
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() => _saving = false);
      showSnack(context, friendlyError(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final prefs = ref.watch(equipmentPreferencesProvider);
    final data = prefs.value;
    if (data != null) _selected ??= {...data.selectedEquipmentIds};

    return GymScaffold(
      appBar: GymAppBar(
        eyebrow: widget.onboarding ? 'BẮT ĐẦU TẬP LUYỆN' : 'CÀI ĐẶT',
        title: 'Thiết bị tập luyện',
        actions: [
          if (widget.onboarding)
            GymGlassAction(
              child: TextButton(
                key: const Key('equipment-skip'),
                style: TextButton.styleFrom(foregroundColor: Colors.white),
                onPressed: _saving ? null : () => Navigator.of(context).pop(),
                child: const Text('Bỏ qua'),
              ),
            ),
        ],
      ),
      bottomNavigationBar: data == null
          ? null
          : SafeArea(
              minimum: const EdgeInsets.fromLTRB(
                AppSpacing.screenH,
                AppSpacing.sm,
                AppSpacing.screenH,
                AppSpacing.md,
              ),
              child: BusyButton(
                key: const Key('equipment-save'),
                busy: _saving,
                onPressed: _save,
                label: 'Lưu thiết bị',
              ),
            ),
      body: prefs.when(
        skipLoadingOnRefresh: !prefs.hasError,
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(equipmentPreferencesProvider),
        ),
        data: (d) => _body(d.equipment),
      ),
    );
  }

  Widget _body(List<EquipmentChoice> all) {
    final selected = _selected!;
    final textTheme = Theme.of(context).textTheme;
    if (all.isEmpty) {
      return const StatusMessage(
        icon: Icons.fitness_center_rounded,
        text: 'Chưa có danh mục thiết bị. Vui lòng thử lại sau.',
      );
    }
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.screenH,
        AppSpacing.lg,
        AppSpacing.screenH,
        AppSpacing.xxl,
      ),
      children: [
        Text(
          'Chọn nơi bạn tập để VieGym lọc bài phù hợp với thiết bị sẵn có. '
          'Bạn có thể đổi lại bất cứ lúc nào.',
          style: textTheme.bodyMedium?.copyWith(color: AppColors.textSecondary),
        ),
        const SizedBox(height: AppSpacing.lg),
        Text('Chọn nhanh', style: textTheme.titleSmall),
        const SizedBox(height: AppSpacing.sm),
        for (final preset in EquipmentPreset.all)
          Padding(
            padding: const EdgeInsets.only(bottom: AppSpacing.sm),
            child: _PresetTile(
              preset: preset,
              selected: _sameSet(preset.idsFrom(all), selected),
              onTap: () => setState(() => _selected = preset.idsFrom(all)),
            ),
          ),
        const SizedBox(height: AppSpacing.md),
        Row(
          children: [
            Expanded(child: Text('Từng thiết bị', style: textTheme.titleSmall)),
            Text(
              'Đã chọn ${selected.length}',
              key: const Key('equipment-count'),
              style: textTheme.labelMedium?.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ],
        ),
        const SizedBox(height: AppSpacing.sm),
        GymCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (i, e) in all.indexed) ...[
                if (i > 0) const Divider(height: 1),
                CheckboxListTile(
                  key: Key('equipment-${e.code}'),
                  value: selected.contains(e.id),
                  title: Text(e.name),
                  controlAffinity: ListTileControlAffinity.trailing,
                  onChanged: (on) => setState(() {
                    final next = {...selected};
                    on == true ? next.add(e.id) : next.remove(e.id);
                    _selected = next;
                  }),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          'Không chọn gì: chỉ gợi ý bài không cần dụng cụ.',
          style: textTheme.bodySmall?.copyWith(color: AppColors.textTertiary),
        ),
      ],
    );
  }

  static bool _sameSet(Set<String> a, Set<String> b) =>
      a.length == b.length && a.containsAll(b);
}

class _PresetTile extends StatelessWidget {
  const _PresetTile({
    required this.preset,
    required this.selected,
    required this.onTap,
  });

  final EquipmentPreset preset;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final icon = switch (preset.key) {
      'full-gym' => Icons.fitness_center_rounded,
      'dumbbell-band' => Icons.sports_gymnastics_rounded,
      _ => Icons.home_rounded,
    };
    return Semantics(
      selected: selected,
      button: true,
      child: Material(
        color: selected ? AppColors.primarySurface : AppColors.surfacePrimary,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(AppRadius.card),
          side: BorderSide(
            color: selected ? AppColors.primaryBorder : AppColors.borderDefault,
            width: selected ? 1.5 : 1,
          ),
        ),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          key: Key('preset-${preset.key}'),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.lg),
            child: Row(
              children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(
                    color: selected
                        ? AppColors.primarySoft
                        : AppColors.surfaceNested,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Icon(
                    icon,
                    color: selected
                        ? AppColors.primary
                        : AppColors.textSecondary,
                  ),
                ),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        preset.label,
                        style: textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        preset.description,
                        style: textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
                Icon(
                  selected
                      ? Icons.check_circle_rounded
                      : Icons.radio_button_unchecked_rounded,
                  color: selected ? AppColors.primary : AppColors.textDisabled,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Mở màn chọn thiết bị lần đầu vào khu Tập luyện nếu người dùng chưa chọn
/// (`onboardingCompleted=false`). Lỗi mạng → im lặng, không chặn màn tập.
Future<void> maybeShowEquipmentOnboarding(
  BuildContext context,
  WidgetRef ref,
) async {
  if (ref.read(equipmentOnboardingPromptedProvider)) return;
  final EquipmentPreferences prefs;
  try {
    prefs = await ref.read(exerciseApiProvider).equipmentPreferences();
  } catch (_) {
    return;
  }
  if (prefs.onboardingCompleted || !context.mounted) return;
  if (!ref.read(equipmentOnboardingPromptedProvider.notifier).claim()) return;
  await Navigator.of(context).push<bool>(
    MaterialPageRoute(
      builder: (_) => const EquipmentSelectionPage(onboarding: true),
    ),
  );
}
