import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../auth/presentation/logout_button.dart';
import '../../../workout/workout_widgets.dart';
import '../application/food_list_controller.dart';
import '../data/food_models.dart';
import 'food_detail_page.dart';
import 'food_widgets.dart';

/// Tra cứu món (UAT bước 17): tìm không dấu, lọc theo nhóm món, tab Yêu thích, tải thêm
/// khi cuộn. Có [onPick] (thực đơn): chạm món → trả món đã chọn thay vì mở chi tiết.
class FoodListPage extends ConsumerStatefulWidget {
  const FoodListPage({
    super.key,
    this.onPick,
    this.title = 'Món ăn',
    this.sectionTabs,
  });

  /// Thanh mục con khi màn là gốc của tab gộp (HomeShell); null khi mở riêng.
  final PreferredSizeWidget? sectionTabs;

  final ValueChanged<FoodSummary>? onPick;
  final String title;

  static const searchDebounce = Duration(milliseconds: 400);

  @override
  ConsumerState<FoodListPage> createState() => _FoodListPageState();
}

class _FoodListPageState extends ConsumerState<FoodListPage> {
  final _search = TextEditingController();
  final _scroll = ScrollController();
  Timer? _debounce;
  bool _favoritesTab = false;

  NotifierProvider<FoodListController, FoodListState> get _provider =>
      _favoritesTab ? favoriteFoodListProvider : foodListProvider;

  FoodListController get _controller => ref.read(_provider.notifier);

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
      FoodListPage.searchDebounce,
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
    if (_debounce?.isActive ?? false) {
      _debounce!.cancel();
      _controller.setKeyword(_search.text);
    }
    setState(() => _favoritesTab = favorites);
    _search.text = ref.read(_provider).query.keyword;
    if (_scroll.hasClients) _scroll.jumpTo(0);
  }

  void _openDetail(FoodSummary f) => Navigator.of(context).push(
    MaterialPageRoute<void>(
      builder: (_) => FoodDetailPage(id: f.id, title: f.name),
    ),
  );

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(_provider);
    final textTheme = Theme.of(context).textTheme;

    return GymScaffold(
      appBar: GymAppBar(
        sectionTabs: widget.sectionTabs,
        eyebrow: 'ẨM THỰC & DINH DƯỠNG VIỆT',
        title: widget.title,
        actions: [
          if (widget.onPick == null)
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
                    label: Text('Tra cứu', key: Key('food-tab-all')),
                    icon: Icon(Icons.search_rounded),
                  ),
                  ButtonSegment(
                    value: true,
                    label: Text('Yêu thích', key: Key('food-tab-favorites')),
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
              key: const Key('food-search'),
              controller: _search,
              textInputAction: TextInputAction.search,
              onChanged: _onSearchChanged,
              onSubmitted: _searchNow,
              maxLength: 100,
              decoration: gymInputDecoration(
                context,
                hintText: 'Tìm món ăn Việt (vd: phở bò, cơm tấm...)',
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
          if (!_favoritesTab) _CategoryChips(selected: state.query.category),
          Padding(
            padding: const EdgeInsets.fromLTRB(
              AppSpacing.screenH,
              2,
              AppSpacing.screenH,
              6,
            ),
            child: Row(
              children: [
                const Icon(
                  Icons.info_outline_rounded,
                  size: 14,
                  color: AppColors.textTertiary,
                ),
                const SizedBox(width: 6),
                Expanded(
                  child: Text(
                    'Số liệu cho 1 khẩu phần (không phải 100 g).',
                    key: const Key('food-basis-note'),
                    style: textTheme.bodySmall?.copyWith(
                      color: AppColors.textSecondary,
                    ),
                  ),
                ),
              ],
            ),
          ),
          Expanded(child: _body(state)),
        ],
      ),
    );
  }

  Widget _body(FoodListState state) {
    if (state.loadingFirst) {
      return const Center(child: CircularProgressIndicator());
    }
    if (state.firstError != null) {
      return ErrorRetry(error: state.firstError!, onRetry: _controller.refresh);
    }
    final overrides = ref.watch(foodFavoritesProvider);
    final items = _favoritesTab
        ? state.items.where((f) => overrides[f.id] ?? true).toList()
        : state.items;
    if (items.isEmpty) {
      if (_favoritesTab) {
        return StatusMessage(
          key: const Key('food-favorites-empty'),
          icon: Icons.favorite_border_rounded,
          text: state.query.keyword.trim().isEmpty
              ? 'Bạn chưa lưu món yêu thích.\nBấm biểu tượng trái tim để lưu món hay dùng.'
              : 'Không có món yêu thích khớp từ khóa.',
          action: OutlinedButton(
            onPressed: () => _switchTab(false),
            child: const Text('Tra cứu món'),
          ),
        );
      }
      return StatusMessage(
        key: const Key('food-empty'),
        icon: Icons.search_off_rounded,
        text: 'Không tìm thấy món phù hợp.',
        action: state.query.isEmpty
            ? null
            : OutlinedButton.icon(
                key: const Key('food-clear-all'),
                onPressed: _clearAll,
                icon: const Icon(Icons.filter_alt_off_rounded, size: 18),
                label: const Text('Xóa tìm kiếm và bộ lọc'),
              ),
      );
    }
    final onPick = widget.onPick;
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
          final f = items[index];
          return Padding(
            padding: const EdgeInsets.only(bottom: 10),
            child: FoodCard(
              food: f,
              onTap: onPick != null ? () => onPick(f) : () => _openDetail(f),
              trailing: onPick == null
                  ? null
                  : Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        FoodFavoriteButton(
                          foodId: f.id,
                          favorite: f.favorite,
                          compact: true,
                        ),
                        IconButton(
                          key: Key('food-info-${f.id}'),
                          tooltip: 'Xem chi tiết',
                          visualDensity: VisualDensity.compact,
                          icon: const Icon(
                            Icons.info_outline_rounded,
                            color: AppColors.textSecondary,
                          ),
                          onPressed: () => _openDetail(f),
                        ),
                      ],
                    ),
            ),
          );
        },
      ),
    );
  }

  Widget _footer(FoodListState state) {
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
            Text(state.moreError.toString(), textAlign: TextAlign.center),
            TextButton(
              key: const Key('food-load-more-retry'),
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
              ? 'Đang hiển thị ${state.items.length}/${state.totalItems} món'
              : 'Đã hiển thị hết ${state.totalItems} món',
          style: Theme.of(context).textTheme.labelMedium
              ?.copyWith(color: AppColors.textTertiary),
        ),
      ),
    );
  }
}

/// Chip nhóm món từ `/food-categories`; lỗi tải → nút thử lại nhỏ, không chặn tìm kiếm.
class _CategoryChips extends ConsumerWidget {
  const _CategoryChips({required this.selected});

  final String? selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final categories = ref.watch(foodCategoriesProvider);
    final controller = ref.read(foodListProvider.notifier);
    final list = categories.value;
    if (list == null) {
      if (!categories.hasError) return const SizedBox(height: AppSpacing.xs);
      return Align(
        alignment: Alignment.centerLeft,
        child: TextButton.icon(
          key: const Key('food-categories-retry'),
          onPressed: () => ref.invalidate(foodCategoriesProvider),
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: const Text('Tải lại nhóm món'),
        ),
      );
    }
    return ConstrainedBox(
      constraints: BoxConstraints.tightFor(
        height: MediaQuery.textScalerOf(context).scale(48).clamp(48.0, 84.0),
      ),
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: AppSpacing.screenH),
        children: [
          for (final (code, name) in [
            (null, 'Tất cả'),
            for (final c in list) (c.code, c.name),
          ])
            Padding(
              padding: const EdgeInsets.only(right: AppSpacing.sm),
              child: Center(
                child: ChoiceChip(
                  key: Key('food-category-${code ?? 'all'}'),
                  label: Text(name),
                  selected: selected == code,
                  onSelected: (_) => controller.setCategory(code),
                ),
              ),
            ),
        ],
      ),
    );
  }
}
