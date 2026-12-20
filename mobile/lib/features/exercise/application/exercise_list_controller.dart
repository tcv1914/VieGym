import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/state/favorite_overrides.dart';
import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/catalog_models.dart';
import '../data/exercise_api.dart';
import '../data/exercise_models.dart';

class ExerciseListState {
  const ExerciseListState({
    this.query = const ExerciseQuery(),
    this.items = const [],
    this.totalItems = 0,
    this.nextPage = 0,
    this.hasNext = false,
    this.loadingFirst = true,
    this.firstError,
    this.loadingMore = false,
    this.moreError,
  });

  final ExerciseQuery query;
  final List<ExerciseSummary> items;
  final int totalItems;
  final int nextPage;
  final bool hasNext;

  /// Đang tải trang đầu của [query]; danh sách cũ đã bị bỏ.
  final bool loadingFirst;
  final Object? firstError;

  /// Lỗi tải trang sau không xóa các bài đã có.
  final bool loadingMore;
  final Object? moreError;

  ExerciseListState copyWith({
    List<ExerciseSummary>? items,
    int? totalItems,
    int? nextPage,
    bool? hasNext,
    bool? loadingFirst,
    Object? firstError,
    bool? loadingMore,
    Object? moreError,
  }) => ExerciseListState(
    query: query,
    items: items ?? this.items,
    totalItems: totalItems ?? this.totalItems,
    nextPage: nextPage ?? this.nextPage,
    hasNext: hasNext ?? this.hasNext,
    loadingFirst: loadingFirst ?? this.loadingFirst,
    firstError: firstError,
    loadingMore: loadingMore ?? this.loadingMore,
    moreError: moreError,
  );
}

/// Danh sách theo truy vấn hiện tại, phân trang từ page 0 theo `hasNext`. Mỗi lần đổi truy
/// vấn tăng [_generation]; response của truy vấn cũ về muộn bị bỏ qua.
///
/// [favoritesOnly]: nguồn là `GET /favorite-exercises` (chỉ dùng từ khóa).
class ExerciseListController extends Notifier<ExerciseListState> {
  ExerciseListController({this.favoritesOnly = false});

  final bool favoritesOnly;
  int _generation = 0;

  ExerciseApi get _api => ref.read(exerciseApiProvider);

  @override
  ExerciseListState build() {
    // Đổi tài khoản/đăng xuất: dựng lại từ đầu, request của phiên trước không còn được ghi.
    final auth = ref.watch(authControllerProvider).value;
    _generation++;
    if (auth is! Authenticated) {
      return const ExerciseListState(
        loadingFirst: false,
        firstError: SessionExpiredException(),
      );
    }
    final generation = _generation;
    Future.microtask(() => _loadFirst(generation));
    return const ExerciseListState();
  }

  Future<ExercisePage> _fetch(ExerciseQuery query, int page) => favoritesOnly
      ? _api.favorites(keyword: query.keyword, page: page)
      : _api.search(query, page: page);

  void setQuery(ExerciseQuery query) {
    if (query == state.query && state.firstError == null) return;
    final generation = ++_generation;
    state = ExerciseListState(query: query);
    _loadFirst(generation);
  }

  void setKeyword(String keyword) => setQuery(state.query.withKeyword(keyword));

  void setCompatibleOnly(bool value) =>
      setQuery(state.query.copyWith(compatibleOnly: value));

  /// Xóa từ khóa và bộ lọc; giữ công tắc thiết bị vì đó là lựa chọn lâu dài.
  void clearQuery() =>
      setQuery(ExerciseQuery(compatibleOnly: state.query.compatibleOnly));

  /// Kéo để làm mới: tải lại trang đầu của truy vấn hiện tại.
  Future<void> refresh() {
    // Giữ danh sách cũ trong lúc tải lại (RefreshIndicator đã có vòng quay), không nháy spinner giữa màn.
    final generation = ++_generation;
    final hadItems = state.items.isNotEmpty;
    state = hadItems
        ? state.copyWith(loadingMore: false, loadingFirst: false)
        : ExerciseListState(query: state.query);
    return _loadFirst(generation, keepOnError: hadItems);
  }

  Future<void> loadMore() async {
    final s = state;
    if (s.loadingFirst || s.loadingMore || !s.hasNext || s.firstError != null) {
      return;
    }
    final generation = _generation;
    state = s.copyWith(loadingMore: true);
    try {
      final page = await _fetch(s.query, s.nextPage);
      if (!_isCurrent(generation)) return;
      // Phòng dữ liệu đổi giữa hai lần tải: không thêm bài đã có.
      final seen = state.items.map((e) => e.id).toSet();
      state = state.copyWith(
        items: [...state.items, ...page.items.where((e) => seen.add(e.id))],
        totalItems: page.totalItems,
        nextPage: s.nextPage + 1,
        hasNext: page.hasNext,
        loadingMore: false,
      );
    } catch (e) {
      if (!_isCurrent(generation)) return;
      state = state.copyWith(loadingMore: false, moreError: e);
    }
  }

  Future<void> _loadFirst(int generation, {bool keepOnError = false}) async {
    try {
      final page = await _fetch(state.query, 0);
      if (!_isCurrent(generation)) return;
      state = state.copyWith(
        items: page.items,
        totalItems: page.totalItems,
        nextPage: 1,
        hasNext: page.hasNext,
        loadingFirst: false,
        loadingMore: false,
      );
    } catch (e) {
      if (!_isCurrent(generation)) return;
      state = keepOnError
          ? state.copyWith(loadingFirst: false, moreError: e)
          : state.copyWith(loadingFirst: false, firstError: e);
    }
  }

  bool _isCurrent(int generation) => ref.mounted && generation == _generation;
}

final exerciseListProvider =
    NotifierProvider.autoDispose<ExerciseListController, ExerciseListState>(
      ExerciseListController.new,
    );

/// Tab "Yêu thích" của thư viện.
final favoriteExerciseListProvider =
    NotifierProvider.autoDispose<ExerciseListController, ExerciseListState>(
      () => ExerciseListController(favoritesOnly: true),
    );

class ExerciseFavorites extends FavoriteOverrides {
  @override
  Future<void> send(String id, bool favorite) =>
      ref.read(exerciseApiProvider).setFavorite(id, favorite);

  @override
  void onSaved() => ref.invalidate(favoriteExerciseListProvider);
}

/// Yêu thích bài tập đã đổi trong phiên (cập nhật lạc quan, lỗi thì hoàn tác).
final exerciseFavoritesProvider =
    NotifierProvider<ExerciseFavorites, Map<String, bool>>(
      ExerciseFavorites.new,
    );

T _requireAuth<T>(Ref ref, T Function() load) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return load();
}

/// Danh mục ít đổi; tải một lần khi cần.
final muscleGroupsProvider = FutureProvider.autoDispose<List<MuscleGroup>>(
  (ref) =>
      _requireAuth(ref, () => ref.read(exerciseApiProvider).muscleGroups()),
  retry: (retryCount, error) => null,
);

final equipmentCatalogProvider = FutureProvider.autoDispose<List<Equipment>>(
  (ref) => _requireAuth(ref, () => ref.read(exerciseApiProvider).equipment()),
  retry: (retryCount, error) => null,
);

final exerciseDetailProvider = FutureProvider.autoDispose
    .family<ExerciseDetail, String>(
      (ref, id) =>
          _requireAuth(ref, () => ref.read(exerciseApiProvider).detail(id)),
      retry: (retryCount, error) => null,
    );

final exerciseAlternativesProvider = FutureProvider.autoDispose
    .family<List<ExerciseSummary>, String>(
      (ref, id) => _requireAuth(
        ref,
        () => ref.read(exerciseApiProvider).alternatives(id),
      ),
      retry: (retryCount, error) => null,
    );
