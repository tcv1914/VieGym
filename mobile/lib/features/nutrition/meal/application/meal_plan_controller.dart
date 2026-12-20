import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../../../ai/insight/application/insight_providers.dart';
import '../../../dashboard/application/dashboard_providers.dart';
import '../data/meal_api.dart';
import '../data/meal_models.dart';

/// BR-N07: ghi được ngày quá khứ và tối đa 7 ngày tới.
const maxDaysAhead = 7;
final firstPlanDate = DateTime.utc(2000);

class MealPlanState {
  const MealPlanState({
    required this.date,
    this.plan,
    this.loading = true,
    this.error,
  });

  final DateTime date;

  /// Luôn là thực đơn của [date]; null khi đang tải lần đầu hoặc lỗi.
  final MealPlan? plan;
  final bool loading;
  final Object? error;
}

/// Thực đơn của ngày đang chọn. Mỗi lần đổi ngày tăng [_generation]; response của ngày cũ về
/// muộn bị bỏ qua (A11). Đổi tài khoản/đăng xuất → build lại, không còn dữ liệu người trước.
class MealPlanController extends Notifier<MealPlanState> {
  int _generation = 0;

  MealApi get _api => ref.read(mealApiProvider);

  @override
  MealPlanState build() {
    final auth = ref.watch(authControllerProvider).value;
    _generation++;
    final day = today();
    if (auth is! Authenticated) {
      return MealPlanState(
        date: day,
        loading: false,
        error: const SessionExpiredException(),
      );
    }
    final generation = _generation;
    Future.microtask(() => _load(generation, day));
    return MealPlanState(date: day);
  }

  bool canWrite(DateTime date) =>
      !dateOnly(date).isAfter(addDays(today(), maxDaysAhead));

  void setDate(DateTime date) {
    final day = dateOnly(date);
    if (day == state.date && state.error == null) return;
    final generation = ++_generation;
    state = MealPlanState(date: day);
    _load(generation, day);
  }

  /// Giữ thực đơn đang hiện trong lúc tải lại (kéo để làm mới).
  Future<void> refresh() {
    final generation = ++_generation;
    final day = state.date;
    state = MealPlanState(date: day, plan: state.plan);
    return _load(generation, day);
  }

  /// Lỗi ném cho form xử lý (giữ dữ liệu đã nhập). Không tự gửi lại.
  Future<void> add({
    required MealType mealType,
    required String foodId,
    required EntryAmount amount,
    DateTime? date,
  }) async => _apply(
    await _api.add(
      date: date ?? state.date,
      mealType: mealType,
      foodId: foodId,
      amount: amount,
    ),
  );

  /// [entry] thuộc thực đơn đang xem (ngày nằm trên path).
  Future<void> updateEntry(
    MealEntry entry, {
    MealType? mealType,
    EntryAmount? amount,
  }) async => _apply(
    await _api.update(
      state.date,
      entry.id,
      mealType: mealType,
      amount: amount,
    ),
  );

  Future<void> deleteEntry(MealEntry entry) async =>
      _apply(await _api.delete(state.date, entry.id));

  /// Tích/bỏ tích một món: đổi ngay trên UI, lỗi thì trả lại và ném cho nơi gọi báo (docs/47 §A4).
  Future<void> setEntryEaten(MealEntry entry, bool eaten) => _optimisticEaten(
    (e) => e.id == entry.id,
    eaten,
    () => _api.setEntryEaten(entry.id, eaten),
  );

  /// "Đã ăn cả bữa" / "Bỏ đánh dấu" cho một bữa của ngày đang xem.
  Future<void> setMealEaten(MealType type, bool eaten) {
    final date = state.date;
    return _optimisticEaten(
      (e) => e.mealType == type,
      eaten,
      () => _api.setMealEaten(date, type, eaten),
    );
  }

  Future<void> _optimisticEaten(
    bool Function(MealEntry) test,
    bool eaten,
    Future<MealPlan> Function() call,
  ) async {
    final before = state.plan;
    final day = state.date;
    // Trạng thái từng món trước khi đổi, để hoàn tác đúng khi lỗi.
    final previous = <String, bool>{
      if (before != null)
        for (final list in before.meals.values)
          for (final e in list)
            if (test(e)) e.id: e.eaten,
    };
    if (before != null) {
      state = MealPlanState(
        date: day,
        plan: before.withEaten(test, eaten),
        loading: false,
      );
    }
    try {
      final plan = await call();
      _apply(plan);
      if (ref.mounted) ref.invalidate(nutritionInsightProvider);
    } catch (e) {
      // Chỉ hoàn lại phần vừa đổi, không ghi đè các thao tác khác đang bay.
      final current = ref.mounted ? state.plan : null;
      if (current != null && current.date == day) {
        state = MealPlanState(
          date: day,
          plan: current.withEatenStates(previous),
          loading: false,
        );
      }
      rethrow;
    }
  }

  /// Mẫu thực đơn và gợi ý AI đều trả về nhật ký ngày sau khi ghi.
  void applySavedPlan(MealPlan plan) => _apply(plan);

  /// Kết quả ghi của ngày khác (người dùng đã đổi ngày khi đang gửi) không ghi đè ngày đang xem.
  void _apply(MealPlan plan) {
    if (!ref.mounted) return;
    // Ghi thành công thì Tổng quan (mọi ngày đã tải) phải tính lại, kể cả khi đã đổi ngày xem.
    ref.invalidate(dashboardProvider);
    if (plan.date != state.date) return;
    ++_generation;
    state = MealPlanState(date: plan.date, plan: plan, loading: false);
  }

  Future<void> _load(int generation, DateTime day) async {
    try {
      final plan = await _api.get(day);
      if (!_isCurrent(generation)) return;
      state = MealPlanState(date: day, plan: plan, loading: false);
    } catch (e) {
      if (!_isCurrent(generation)) return;
      state = MealPlanState(
        date: day,
        plan: state.plan,
        loading: false,
        error: e,
      );
    }
  }

  bool _isCurrent(int generation) => ref.mounted && generation == _generation;
}

final mealPlanProvider =
    NotifierProvider.autoDispose<MealPlanController, MealPlanState>(
      MealPlanController.new,
    );
