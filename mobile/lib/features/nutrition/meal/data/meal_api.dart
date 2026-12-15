import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import 'meal_models.dart';

/// /api/v1/meal-plans (docs/54 §3). Mọi thao tác ghi trả cả thực đơn ngày sau khi ghi.
class MealApi {
  MealApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/meal-plans';

  String _entry(DateTime date, String id) =>
      '$_base/${isoDate(date)}/entries/${Uri.encodeComponent(id)}';

  Future<MealPlan> get(DateTime date) async => MealPlan.fromJson(
    (await _auth.authorizedRequest('GET', '$_base?date=${isoDate(date)}'))!,
  );

  /// Không tự gửi lại: mỗi lần thêm là một mục riêng (NUT-BR08). 201 → thực đơn ngày.
  Future<MealPlan> add({
    required DateTime date,
    required MealType mealType,
    int mealSortOrder = 1,
    required String foodId,
    required EntryAmount amount,
    String? note,
  }) async => MealPlan.fromJson(
    (await _auth.authorizedRequest(
      'POST',
      '$_base/${isoDate(date)}/entries',
      body: {
        'mealType': mealType.code,
        'mealSortOrder': mealSortOrder,
        'foodId': foodId,
        ..._amountBody(amount),
        'note': ?note,
      },
    ))!,
  );

  /// Chỉ gửi trường đổi. [amount] null = giữ nguyên số lượng.
  Future<MealPlan> update(
    DateTime date,
    String entryId, {
    MealType? mealType,
    EntryAmount? amount,
    String? note,
  }) async => MealPlan.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      _entry(date, entryId),
      body: {
        'mealType': ?mealType?.code,
        if (amount != null) ..._amountBody(amount),
        'note': ?note,
      },
    ))!,
  );

  /// Tích/bỏ tích một món; ngày tương lai → 422 MEAL_DATE_IN_FUTURE.
  Future<MealPlan> setEntryEaten(String entryId, bool eaten) async =>
      MealPlan.fromJson(
        (await _auth.authorizedRequest(
          'PUT',
          '$_base/entries/${Uri.encodeComponent(entryId)}/eaten',
          body: {'eaten': eaten},
        ))!,
      );

  /// Tích/bỏ tích cả bữa trong ngày.
  Future<MealPlan> setMealEaten(
    DateTime date,
    MealType mealType,
    bool eaten,
  ) async => MealPlan.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      '$_base/eaten',
      body: {'date': isoDate(date), 'mealType': mealType.code, 'eaten': eaten},
    ))!,
  );

  /// Spec: 204 không body → tải lại thực đơn ngày; nếu server trả luôn thực đơn thì dùng.
  Future<MealPlan> delete(DateTime date, String entryId) async {
    final json = await _auth.authorizedRequest('DELETE', _entry(date, entryId));
    return json == null ? get(date) : MealPlan.fromJson(json);
  }

  Map<String, Object?> _amountBody(EntryAmount a) => a.inputAmount != null
      ? {'inputAmount': a.inputAmount, 'inputUnit': 'GRAM'}
      : {'servingMultiplier': a.servingMultiplier};
}

final mealApiProvider = Provider<MealApi>(
  (ref) => MealApi(ref.watch(authRepositoryProvider)),
);
