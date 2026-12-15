import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/data/auth_repository.dart';
import 'catalog_models.dart';
import 'exercise_models.dart';

/// Thư viện bài tập + danh mục + thiết bị của người dùng (docs/50 §4), qua [AuthRepository]
/// để có Bearer + refresh.
class ExerciseApi {
  ExerciseApi(this._auth);

  final AuthRepository _auth;

  static const pageSize = 20;

  static String _id(String id) => Uri.encodeComponent(id);

  /// Query string do [Uri] encode, không nối chuỗi tay (từ khóa có dấu, &, %...).
  Future<ExercisePage> search(
    ExerciseQuery query, {
    required int page,
    int size = pageSize,
  }) async {
    final path = Uri(
      path: '/api/v1/exercises',
      queryParameters: query.toQueryParameters(page: page, size: size),
    ).toString();
    return ExercisePage.fromJson((await _auth.authorizedRequest('GET', path))!);
  }

  /// `GET /favorite-exercises?q&page&size`.
  Future<ExercisePage> favorites({
    String keyword = '',
    required int page,
    int size = pageSize,
  }) async {
    final path = Uri(
      path: '/api/v1/favorite-exercises',
      queryParameters: {
        if (keyword.trim().isNotEmpty) 'q': keyword.trim(),
        'page': '$page',
        'size': '$size',
      },
    ).toString();
    return ExercisePage.fromJson((await _auth.authorizedRequest('GET', path))!);
  }

  /// PUT thêm / DELETE bỏ; idempotent, trả 204.
  Future<void> setFavorite(String exerciseId, bool favorite) =>
      _auth.authorizedRequest(
        favorite ? 'PUT' : 'DELETE',
        '/api/v1/favorite-exercises/${_id(exerciseId)}',
      );

  Future<ExerciseDetail> detail(String id) async => ExerciseDetail.fromJson(
    (await _auth.authorizedRequest('GET', '/api/v1/exercises/${_id(id)}'))!,
  );

  Future<List<ExerciseSummary>> alternatives(String id, {int limit = 5}) async {
    final data = await _auth.authorizedRequestJson(
      'GET',
      '/api/v1/exercises/${_id(id)}/alternatives?limit=$limit',
    );
    // Nhận cả mảng trần lẫn trang {content}.
    final list = data is Map<String, dynamic> ? data['content'] : data;
    return (list as List? ?? const [])
        .map((e) => ExerciseSummary.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<List<MuscleGroup>> muscleGroups() async =>
      ((await _auth.authorizedRequestJson('GET', '/api/v1/muscle-groups'))
              as List)
          .map((e) => MuscleGroup.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<List<Equipment>> equipment() async =>
      ((await _auth.authorizedRequestJson('GET', '/api/v1/equipment')) as List)
          .map((e) => Equipment.fromJson(e as Map<String, dynamic>))
          .toList();

  Future<EquipmentPreferences> equipmentPreferences() async =>
      EquipmentPreferences.fromJson(
        (await _auth.authorizedRequest(
          'GET',
          '/api/v1/preferences/equipment',
        ))!,
      );

  /// Thay toàn bộ danh sách; rỗng hợp lệ.
  Future<EquipmentPreferences> saveEquipmentPreferences(
    Set<String> equipmentIds,
  ) async => EquipmentPreferences.fromJson(
    (await _auth.authorizedRequest(
      'PUT',
      '/api/v1/preferences/equipment',
      body: {'equipmentIds': equipmentIds.toList()},
    ))!,
  );
}

final exerciseApiProvider = Provider<ExerciseApi>(
  (ref) => ExerciseApi(ref.watch(authRepositoryProvider)),
);
