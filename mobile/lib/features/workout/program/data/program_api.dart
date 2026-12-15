import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../auth/data/auth_repository.dart';
import 'program_models.dart';

/// /api/v1/workout-programs (docs/05 §6). Không tự gửi lại POST/PUT khi lỗi mạng:
/// server có thể đã ghi, gửi lại sẽ tạo bản trùng (docs/16 §6).
class ProgramApi {
  ProgramApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/workout-programs';

  Future<List<ProgramSummary>> list({bool templates = false}) async {
    final json = await _auth.authorizedRequestJson(
      'GET',
      templates ? '$_base/templates' : _base,
    );
    final items = json is List
        ? json
        : ((json as Map<String, dynamic>)['content'] ??
              json['items'] ??
              const []) as List;
    return items
        .map((e) => ProgramSummary.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<ProgramDetail> detail(String id) async => ProgramDetail.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '$_base/${Uri.encodeComponent(id)}',
    ))!,
  );

  Future<ProgramDetail> copyTemplate(String templateId) async =>
      ProgramDetail.fromJson(
        (await _auth.authorizedRequest(
          'POST',
          '$_base/templates/${Uri.encodeComponent(templateId)}/copy',
        ))!,
      );

  /// [body] từ `ProgramDraft.toJson()`.
  Future<ProgramDetail> create(Map<String, dynamic> body) async =>
      ProgramDetail.fromJson(
        (await _auth.authorizedRequest('POST', _base, body: body))!,
      );

  Future<ProgramDetail> update(String id, Map<String, dynamic> body) async =>
      ProgramDetail.fromJson(
        (await _auth.authorizedRequest(
          'PUT',
          '$_base/${Uri.encodeComponent(id)}',
          body: body,
        ))!,
      );

  /// docs/46 §1: 204. Server xóa hẳn hoặc xóa mềm (hủy lịch chưa tập); 404 nếu đã xóa.
  Future<void> delete(String id) async {
    await _auth.authorizedRequest(
      'DELETE',
      '$_base/${Uri.encodeComponent(id)}',
    );
  }

  Future<ProgramDetail> activate(String id) async => ProgramDetail.fromJson(
    (await _auth.authorizedRequest(
      'POST',
      '$_base/${Uri.encodeComponent(id)}/activate',
    ))!,
  );
}

final programApiProvider = Provider<ProgramApi>(
  (ref) => ProgramApi(ref.watch(authRepositoryProvider)),
);
