import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/data/auth_repository.dart';
import 'log_models.dart';

/// /api/v1/workout-logs: chỉ đọc (docs/53 D10). Log được tạo bởi finish session.
class LogApi {
  LogApi(this._auth);

  final AuthRepository _auth;

  static const _base = '/api/v1/workout-logs';

  Future<LogDetail> detail(String id) async => LogDetail.fromJson(
    (await _auth.authorizedRequest(
      'GET',
      '$_base/${Uri.encodeComponent(id)}',
    ))!,
  );

  /// Khoảng đóng [from, to] theo ngày tập; null = không giới hạn.
  Future<LogPage> list({
    DateTime? from,
    DateTime? to,
    int page = 0,
    int size = 20,
  }) async {
    final path = Uri(
      path: _base,
      queryParameters: {
        'from': ?(from == null ? null : isoDate(from)),
        'to': ?(to == null ? null : isoDate(to)),
        'page': '$page',
        'size': '$size',
        'sort': 'completedAt,desc',
      },
    ).toString();
    return LogPage.fromJson((await _auth.authorizedRequest('GET', path))!);
  }
}

final logApiProvider = Provider<LogApi>(
  (ref) => LogApi(ref.watch(authRepositoryProvider)),
);
