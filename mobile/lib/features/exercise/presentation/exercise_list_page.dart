import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/error_text.dart';
import '../../../core/theme/app_colors.dart';
import '../../../core/theme/app_spacing.dart';
import '../../../core/ui/gym_ui.dart';
import '../../auth/presentation/logout_button.dart';
import '../../workout/workout_widgets.dart';
import '../application/exercise_list_controller.dart';
import '../data/catalog_models.dart';
import '../data/exercise_models.dart';
import 'equipment_selection_page.dart';
import 'exercise_detail_page.dart';
import 'exercise_filter_sheet.dart';
import 'exercise_widgets.dart';

/// Thư viện bài tập (UAT bước 10): tìm theo tên EN/VI, lọc nhóm cơ / thiết bị / độ khó,
/// công tắc "Phù hợp thiết bị của tôi", tab Yêu thích.
class ExerciseListPage extends ConsumerStatefulWidget {
  const ExerciseListPage({super.key, this.sectionTabs});

  /// Thanh mục con khi màn là gốc của tab gộp (HomeShell); null khi mở riêng.
  final PreferredSizeWidget? sectionTabs;

  /// Chờ người dùng ngừng gõ rồi mới gọi API.
  static const searchDebounce = Duration(milliseconds: 400);

  @override
  ConsumerState<ExerciseListPage> createState() => _ExerciseListPageState();
}

class _ExerciseListPageState extends ConsumerState<ExerciseListPage> {
  final _search = TextEditingController();
  final _scroll = ScrollController();
  Timer? _debounce;
  bool _favoritesTab = false;

  NotifierProvider<ExerciseListController, ExerciseListState> get _provider =>
      _favoritesTab ? favoriteExerciseListProvider : exerciseListProvider;

  ExerciseListController get _controller => ref.read(_provider.notifier);

  @override
  void initState() {
    super.initState();
    _scroll.addListener(() {
      if (_scroll.position.extentAfter < 300) _controller.loadMore();
    });
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _search.dispose();
    _scroll.dispose();
    super.dispose();
  }

  void _onSearchChanged(String value) {
    _debounce?.cancel();
    _debounce = Timer(
      ExerciseListPage.searchDebounce,
      () => _controller.setKeyword(value),
    );
  }

  void _searchNow(String value) {
    _debounce?.cancel();
    _controller.setKeyword(value);
  }

  void _clearAll() {
    _debounce?.cancel();
    _search.clear();
    _controller.clearQuery();
  }

  void _switchTab(bool favorites) {
    if (favorites == _favoritesTab) return;
    // Áp từ khóa đang gõ dở cho tab hiện tại trước khi rời.
    if (_debounce?.isActive ?? false) {
      _debounce!.cancel();
      _controller.setKeyword(_search.text);
    }
    setState(() => _favoritesTab = favorites);
    _search.text = ref.read(_provider).query.keyword;
    if (_scroll.hasClients) _scroll.jumpTo(0);
  }

  Future<void> _openFilters() async {
    final muscles = ref.read(muscleGroupsProvider).value;
    final equipment = ref.read(equipmentCatalogProvider).value;
    if (muscles == null || equipment == null) {
      ref
        ..invalidate(muscleGroupsProvider)
        ..invalidate(equipmentCatalogProvider);
      showSnack(context, 'Chưa tải được danh mục lọc, vui lòng thử lại.');
      return;
    }
    // Áp từ khóa đang gõ dở để bộ lọc không làm mất nó.
    _debounce?.cancel();
    final current = ref
        .read(exerciseListProvider)
        .query
        .withKeyword(_search.text);
    final next = await showExerciseFilterSheet(
      context,
      muscleGroups: muscles,
      equipment: equipment,
      current: current,
    );
    if (next != null) ref.read(exerciseListProvider.notifier).setQuery(next);
  }

  Future<void> _openEquipment() => Navigator.of(context).push<bool>(
    MaterialPageRoute(builder: (_) => const EquipmentSelectionPage()),
  );

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(_provider);
    // Tải sẵn danh mục cho bộ lọc và nhãn chip.
    final muscles = ref.watch(muscleGroupsProvider).value ?? const [];
    final equipment = ref.watch(equipmentCatalogProvider).value ?? const [];
    final filterCount = ref.watch(
      exerciseListProvider.select((s) => s.query.filterCount),
    );

    return GymScaffold(
      appBar: GymAppBar(
        sectionTabs: widget.sectionTabs,
        eyebrow: 'KHO ĐỘNG TÁC TẬP LUYỆN',
        title: 'Thư viện bài tập',
        actions: [
          GymGlassAction(
            child: IconButton(
              key: const Key('exercise-equipment-settings'),
              tooltip: 'Thiết bị tập luyện',
              visualDensity: VisualDensity.compact,
              onPressed: _openEquipment,
              icon: const Icon(Icons.handyman_outlined),
            ),
          ),
          if (!_favoritesTab)
            GymGlassAction(
              child: IconButton(
                key: const Key('exercise-filter'),
                tooltip: 'Bộ lọc',
                visualDensity: VisualDensity.compact,
                onPressed: _openFilters,
                icon: Badge(
                  isLabelVisible: filterCount > 0,
                  label: Text('$filterCount'),
                  child: const Icon(Icons.tune_rounded),
                ),
              ),
            ),
          const GymGlassAction(child: LogoutButton()),
        ],
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              AppSpacing.screenH,
              AppSpacing.md,
              AppSpacing.screenH,
              0,
            ),
            child: SizedBox(
              width: double.infinity,
              child: SegmentedButton<bool>(
                showSelectedIcon: false,
                segments: const [
                  ButtonSegment(
                    value: false,
                    label: Text('Thư viện', key: Key('exercise-tab-all')),
                    icon: Icon(Icons.list_alt_rounded),
                  ),
                  ButtonSegment(
                    value: true,
                    label: Text(
                      'Yêu thích',
                      key: Key('exercise-tab-favorites'),
                    ),
                    icon: Icon(Icons.favorite_border_rounded),
                  ),
                ],
                selected: {_favoritesTab},
                onSelectionChanged: (s) => _switchTab(s.first),
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(
              AppSpacing.screenH,
              AppSpacing.md,
              AppSpacing.screenH,
              AppSpacing.xs,
            ),
            child: TextField(
              key: const Key('exercise-search'),
              controller: _search,
              textInputAction: TextInputAction.search,
              onChanged: _onSearchChanged,
              onSubmitted: _searchNow,
              maxLength: 100,
              decoration: gymInputDecoration(
                context,
                hintText: 'Tìm theo tên Việt hoặc Anh (vd: đẩy ngực, bench...)',
                prefixIcon: Icons.search_rounded,
                suffixIcon: ListenableBuilder(
                  listenable: _search,
                  builder: (context, _) => _search.text.isEmpty
                      ? const SizedBox.shrink()
                      : IconButton(
                          tooltip: 'Xóa',
                          onPressed: () {
                            _search.clear();
                            _searchNow('');
                          },
                          icon: const Icon(Icons.clear_rounded, size: 20),
                        ),
                ),
              ).copyWith(counterText: ''),
            ),
          ),
          if (!_favoritesTab)
            _FilterRow(
              query: state.query,
              muscles: muscles,
              equipment: equipment,
            ),
          Expanded(child: _body(state)),
        ],
      ),
    );
  }

  Widget _body(ExerciseListState state) {
    if (state.loadingFirst) {
      return const Center(child: CircularProgressIndicator());
    }
    if (state.firstError != null) {
      return GymStateView(
        icon: Icons.error_outline_rounded,
        accent: AppColors.error,
        message: friendlyError(state.firstError),
        action: FilledButton.icon(
          onPressed: _controller.refresh,
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: const Text('Thử lại'),
        ),
      );
    }
    final overrides = ref.watch(exerciseFavoritesProvider);
    // Tab Yêu thích: bài vừa bỏ thích biến mất ngay, không chờ tải lại.
    final items = _favoritesTab
        ? state.items.where((e) => overrides[e.id] ?? true).toList()
        : state.items;
    if (items.isEmpty) return _empty(state);

    return RefreshIndicator(
      onRefresh: _controller.refresh,
      child: ListView.builder(
        controller: _scroll,
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.screenH,
          AppSpacing.xs,
          AppSpacing.screenH,
          AppSpacing.xxl,
        ),
        itemCount: items.length + 1,
        itemBuilder: (context, index) {
          if (index == items.length) return _footer(state);
          final e = items[index];
          return Padding(
            padding: const EdgeInsets.only(bottom: 10),
            child: ExerciseCard(
              exercise: e,
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute(
                  builder: (_) => ExerciseDetailPage(id: e.id, title: e.name),
                ),
              ),
            ),
          );
        },
      ),
    );
  }

  Widget _empty(ExerciseListState state) {
    if (_favoritesTab) {
      return GymStateView(
        key: const Key('exercise-favorites-empty'),
        icon: Icons.favorite_border_rounded,
        message: state.query.keyword.trim().isEmpty
            ? 'Bạn chưa có bài tập yêu thích.\nBấm biểu tượng trái tim để lưu bài.'
            : 'Không có bài yêu thích khớp từ khóa.',
        action: OutlinedButton(
          onPressed: () => _switchTab(false),
          child: const Text('Xem thư viện'),
        ),
      );
    }
    if (state.query.compatibleOnly &&
        state.query.filterCount == 0 &&
        state.query.keyword.trim().isEmpty) {
      return GymStateView(
        icon: Icons.handyman_outlined,
        message: 'Chưa có bài phù hợp với thiết bị bạn đã chọn.',
        action: OutlinedButton(
          key: const Key('exercise-empty-equipment'),
          onPressed: _openEquipment,
          child: const Text('Chọn thiết bị'),
        ),
      );
    }
    return GymStateView(
      icon: Icons.search_off_rounded,
      message: 'Không tìm thấy bài tập phù hợp.',
      action: state.query.isEmpty
          ? null
          : OutlinedButton.icon(
              key: const Key('exercise-clear-all'),
              onPressed: _clearAll,
              icon: const Icon(Icons.filter_alt_off_rounded, size: 18),
              label: const Text('Xóa tìm kiếm và bộ lọc'),
            ),
    );
  }

  Widget _footer(ExerciseListState state) {
    if (state.loadingMore) {
      return const Padding(
        padding: EdgeInsets.all(AppSpacing.lg),
        child: Center(child: CircularProgressIndicator()),
      );
    }
    if (state.moreError != null) {
      return Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          children: [
            Text(friendlyError(state.moreError), textAlign: TextAlign.center),
            TextButton(
              key: const Key('exercise-load-more-retry'),
              onPressed: _controller.loadMore,
              child: const Text('Tải lại trang sau'),
            ),
          ],
        ),
      );
    }
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: AppSpacing.lg),
      child: Center(
        child: Text(
          state.hasNext
              ? 'Đang hiển thị ${state.items.length}/${state.totalItems} bài'
              : 'Đã hiển thị hết ${state.totalItems} bài',
          style: Theme.of(context).textTheme.labelMedium
              ?.copyWith(color: AppColors.textTertiary),
        ),
      ),
    );
  }
}

/// Công tắc thiết bị + bộ lọc đang áp dụng (bấm x để bỏ từng điều kiện).
class _FilterRow extends ConsumerWidget {
  const _FilterRow({
    required this.query,
    required this.muscles,
    required this.equipment,
  });

  final ExerciseQuery query;
  final List<MuscleGroup> muscles;
  final List<Equipment> equipment;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final controller = ref.read(exerciseListProvider.notifier);
    final m = query.muscleGroupId;
    final e = query.equipmentId;
    final d = query.difficulty;
    String label<T>(
      List<T> list,
      String id,
      String Function(T) idOf,
      String Function(T) nameOf,
    ) => list.where((x) => idOf(x) == id).map(nameOf).firstOrNull ?? '…';

    return SizedBox(
      height: MediaQuery.textScalerOf(context).scale(48).clamp(48.0, 80.0),
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: AppSpacing.screenH),
        children: [
          Center(
            child: FilterChip(
              key: const Key('exercise-compatible'),
              avatar: const Icon(Icons.handyman_outlined, size: 18),
              label: const Text('Phù hợp thiết bị của tôi'),
              selected: query.compatibleOnly,
              showCheckmark: false,
              onSelected: controller.setCompatibleOnly,
            ),
          ),
          if (m != null)
            _chip(
              label(muscles, m, (x) => x.id, (x) => x.name),
              () => controller.setQuery(
                query.withFilters(equipmentId: e, difficulty: d),
              ),
            ),
          if (e != null)
            _chip(
              label(equipment, e, (x) => x.id, (x) => x.name),
              () => controller.setQuery(
                query.withFilters(muscleGroupId: m, difficulty: d),
              ),
            ),
          if (d != null)
            _chip(
              difficultyLabel(d),
              () => controller.setQuery(
                query.withFilters(muscleGroupId: m, equipmentId: e),
              ),
            ),
        ],
      ),
    );
  }

  Widget _chip(String label, VoidCallback onDeleted) => Padding(
    padding: const EdgeInsets.only(left: AppSpacing.sm),
    child: Center(
      child: InputChip(
        label: Text(label),
        selected: true,
        showCheckmark: false,
        onPressed: onDeleted,
        onDeleted: onDeleted,
      ),
    ),
  );
}
