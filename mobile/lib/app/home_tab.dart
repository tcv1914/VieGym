import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Thứ tự tab trong [HomeShell]. Tổng quan dẫn tới các tab khác qua [homeTabProvider].
///
/// Tập luyện gộp Lịch tập · Giáo án · Bài tập; Dinh dưỡng gộp Thực đơn · Món ăn
/// (mục con trong [trainingTabProvider], [nutritionTabProvider]).
enum HomeTab { dashboard, training, nutrition, health, coach }

enum TrainingTab { schedule, programs, exercises }

enum NutritionTab { mealPlan, foods }

class TabSelector<T> extends Notifier<T> {
  TabSelector(this._initial);

  final T _initial;

  @override
  T build() => _initial;

  void select(T value) => state = value;
}

/// autoDispose: đăng xuất (HomeShell bị gỡ) → lần đăng nhập sau bắt đầu ở Tổng quan.
final homeTabProvider =
    NotifierProvider.autoDispose<TabSelector<HomeTab>, HomeTab>(
      () => TabSelector(HomeTab.dashboard),
    );

final trainingTabProvider =
    NotifierProvider.autoDispose<TabSelector<TrainingTab>, TrainingTab>(
      () => TabSelector(TrainingTab.schedule),
    );

final nutritionTabProvider =
    NotifierProvider.autoDispose<TabSelector<NutritionTab>, NutritionTab>(
      () => TabSelector(NutritionTab.mealPlan),
    );
