import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../auth/application/auth_controller.dart';
import '../../../auth/data/auth_models.dart';
import '../data/insight_api.dart';
import '../data/insight_models.dart';

/// Thẻ huấn luyện viên AI. Phụ thuộc phiên đăng nhập: đổi tài khoản → tải lại, không lộ dữ liệu cũ.
/// Đánh giá được server cache theo ngày nên mở lại thẻ không tốn thêm lượt AI.
abstract class InsightController extends AsyncNotifier<Insight> {
  Future<Insight> fetch(InsightApi api);

  InsightApi get _api => ref.read(insightApiProvider);

  @override
  Future<Insight> build() async {
    final auth = ref.watch(authControllerProvider).value;
    if (auth is! Authenticated) throw const SessionExpiredException();
    return fetch(_api);
  }
}

class TrainingInsightController extends InsightController {
  @override
  Future<Insight> fetch(InsightApi api) => api.trainingInsight();
}

class NutritionInsightController extends InsightController {
  NutritionInsightController(this.date);

  final DateTime date;

  @override
  Future<Insight> fetch(InsightApi api) => api.nutritionInsight(date);
}

/// Đánh giá tổng hợp ở tab Sức khỏe: chỉ nơi này có "Đánh giá lại".
class HealthInsightController extends InsightController {
  @override
  Future<Insight> fetch(InsightApi api) => api.healthInsight();

  /// Lỗi (hết lượt, AI lỗi) ném cho thẻ báo; dữ liệu đang hiện được giữ nguyên.
  Future<void> refreshEvaluation() async {
    final fresh = await _api.refreshHealth();
    if (ref.mounted) state = AsyncData(fresh);
  }
}

final trainingInsightProvider =
    AsyncNotifierProvider.autoDispose<TrainingInsightController, Insight>(
      TrainingInsightController.new,
      // Lỗi có mã (409 PROFILE_REQUIRED...) cần hiện ngay; người dùng tự bấm "Thử lại".
      retry: (retryCount, error) => null,
    );

final healthInsightProvider =
    AsyncNotifierProvider.autoDispose<HealthInsightController, Insight>(
      HealthInsightController.new,
      retry: (retryCount, error) => null,
    );

final nutritionInsightProvider = AsyncNotifierProvider.autoDispose
    .family<NutritionInsightController, Insight, DateTime>(
      (date) => NutritionInsightController(dateOnly(date)),
      retry: (retryCount, error) => null,
    );
