import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';
import 'food_models.dart';

/// `/foods`, `/food-categories`, `/favorite-foods` (docs/50 §4).
class FoodApi {
  FoodApi(this._auth);

  final AuthRepository _auth;

  static const pageSize = 20;

  Future<FoodPage> search(
    FoodQuery query, {
    required int page,
    int size = pageSize,
  }) async {
    final path = Uri(
      path: '/api/v1/foods',
      queryParameters: query.toQueryParameters(page: page, size: size),
    ).toString();
    return FoodPage.fromJson((await _auth.authorizedRequest('GET', path))!);
  }

  /// `GET /favorite-foods?q&page&size`.
  Future<FoodPage> favorites({
    String keyword = '',
    required int page,
    int size = pageSize,
  }) async {
    final path = Uri(
      path: '/api/v1/favorite-foods',
      queryParameters: {
        if (keyword.trim().isNotEmpty) 'q': keyword.trim(),
        'page': '$page',
        'size': '$size',
      },
    ).toString();
    return FoodPage.fromJson((await _auth.authorizedRequest('GET', path))!);
  }

  /// PUT thêm / DELETE bỏ; idempotent, trả 204.
  Future<void> setFavorite(String foodId, bool favorite) =>
      _auth.authorizedRequest(
        favorite ? 'PUT' : 'DELETE',
        '/api/v1/favorite-foods/${Uri.encodeComponent(foodId)}',
      );

  Future<FoodDetail> detail(String id) async => FoodDetail.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '/api/v1/foods/${Uri.encodeComponent(id)}',
    ))!,
  );

  Future<List<FoodCategory>> categories() async =>
      ((await _auth.authorizedRequestJson('GET', '/api/v1/food-categories'))
              as List)
          .map((e) => FoodCategory.fromJson(e as Map<String, dynamic>))
          .toList();
}

final foodApiProvider = Provider<FoodApi>(
  (ref) => FoodApi(ref.watch(authRepositoryProvider)),
);
