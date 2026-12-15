import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/application/auth_controller.dart';
import '../../auth/data/auth_models.dart';
import '../data/progress_api.dart';
import '../data/progress_models.dart';

final progressSummaryProvider = FutureProvider.autoDispose<ProgressSummary>((
  ref,
) {
  final auth = ref.watch(authControllerProvider).value;
  if (auth is! Authenticated) throw const SessionExpiredException();
  return ref.read(progressApiProvider).summary();
}, retry: (retryCount, error) => null);
