import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/data/auth_repository.dart';
import 'progress_models.dart';

class ProgressApi {
  ProgressApi(this._auth);

  final AuthRepository _auth;

  Future<ProgressSummary> summary() async => ProgressSummary.fromJson(
    (await _auth.authorizedRequest('GET', '/api/v1/progress/summary'))!,
  );
}

final progressApiProvider = Provider<ProgressApi>(
  (ref) => ProgressApi(ref.watch(authRepositoryProvider)),
);
