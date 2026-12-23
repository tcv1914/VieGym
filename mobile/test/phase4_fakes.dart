import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/features/ai/insight/data/insight_api.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/dashboard/data/dashboard_api.dart';
import 'package:mobile/features/dashboard/data/dashboard_models.dart';
import 'package:mobile/features/health/data/health_api.dart';
import 'package:mobile/features/health/data/health_models.dart';
import 'package:mobile/features/onboarding/data/onboarding_draft.dart';
import 'package:mobile/features/profile/data/progress_api.dart';
import 'package:mobile/features/profile/data/progress_models.dart';
import 'package:mobile/features/weight/data/weight_api.dart';
import 'package:mobile/features/weight/data/weight_models.dart';

import 'insight_fakes.dart';

/// Đã đăng nhập sẵn; [healthDone]/[equipmentDone] là cờ onboarding.
class FakeAuth extends AuthController {
  FakeAuth({this.healthDone = true, this.equipmentDone = true});

  final bool healthDone;
  final bool equipmentDone;

  @override
  Future<AuthState> build() async => Authenticated(
    AuthUser(
      id: 'u1',
      email: 'u1@example.com',
      fullName: 'Minh',
      role: 'USER',
      hasHealthProfile: healthDone,
      equipmentCompleted: equipmentDone,
    ),
  );
}

class MemoryDraftStore implements OnboardingDraftStore {
  MemoryDraftStore([this.draft]);

  OnboardingDraft? draft;
  bool cleared = false;

  @override
  Future<OnboardingDraft?> load(String userId) async => draft;

  @override
  Future<void> save(String userId, OnboardingDraft d) async => draft = d;

  @override
  Future<void> clear(String userId) async {
    draft = null;
    cleared = true;
  }
}

Map<String, dynamic> completeResult() => {
  'profile': {
    'dateOfBirth': '1998-05-20',
    'gender': 'MALE',
    'calculationSex': 'MALE',
    'heightCm': 172.5,
    'currentWeightKg': 70.2,
    'activityLevel': 'MODERATE',
    'fitnessGoal': 'GAIN_MUSCLE',
    'trainingExperience': 'INTERMEDIATE',
    'targetWeightKg': 65.0,
  },
  'calculationStatus': 'COMPLETE',
  'metrics': {'bmi': 23.59, 'bmrKcal': 1645.13, 'tdeeKcal': 2549.95},
  'nutritionTarget': {
    'caloriesKcal': 2849.95,
    'proteinG': 140.4,
    'carbsG': 393.96,
    'fatG': 79.17,
  },
};

class FakeHealthApi implements HealthApi {
  FakeHealthApi({Map<String, dynamic>? result})
    : result = HealthResult.fromJson(result ?? completeResult());

  HealthResult result;
  final posts = <Map<String, Object?>>[];
  final puts = <Map<String, Object?>>[];
  final names = <String>[];
  int metricsCalls = 0;

  @override
  Future<HealthResult> create(HealthProfileInput input) async {
    posts.add(input.toCreateJson());
    return result;
  }

  @override
  Future<HealthResult> update(HealthProfileInput input) async {
    puts.add(input.toUpdateJson());
    return result;
  }

  @override
  Future<HealthResult> fetchMetrics() async {
    metricsCalls++;
    return result;
  }

  @override
  Future<HealthProfileInput?> fetchProfile() async => result.profile;

  @override
  Future<void> updateDisplayName(String displayName) async =>
      names.add(displayName);

  List<String> avoidFoods = [];
  final avoidSaves = <List<String>>[];

  @override
  Future<List<String>> fetchAvoidFoods() async => [...avoidFoods];

  @override
  Future<List<String>> saveAvoidFoods(List<String> foods) async {
    avoidSaves.add([...foods]);
    return avoidFoods = [...foods];
  }
}

class FakeProgressApi implements ProgressApi {
  FakeProgressApi(this.json);

  final Map<String, dynamic> json;

  @override
  Future<ProgressSummary> summary() async => ProgressSummary.fromJson(json);
}

class FakeWeightApi implements WeightApi {
  FakeWeightApi({this.sufficient = true});

  final bool sufficient;
  final puts = <({DateTime date, double kg})>[];
  int trendCalls = 0;
  int listCalls = 0;
  bool metricsUpdated = true;

  @override
  Future<List<WeightLog>> list({int page = 0, int size = 100}) async {
    listCalls++;
    return [
      WeightLog(logDate: parseIsoDate('2026-12-14'), weightKg: 70.4),
    ];
  }

  @override
  Future<WeightUpdateResult> put({
    required DateTime date,
    required double weightKg,
    String? note,
  }) async {
    puts.add((date: date, kg: weightKg));
    return WeightUpdateResult(
      weightLog: WeightLog(logDate: date, weightKg: weightKg),
      metricsUpdated: metricsUpdated,
    );
  }

  @override
  Future<WeightTrend> trend({int days = 30}) async {
    trendCalls++;
    final to = today();
    return WeightTrend(
      days: days,
      from: addDays(to, -days + 1),
      to: to,
      sufficientData: sufficient,
      startWeightKg: sufficient ? 71.5 : null,
      currentWeightKg: 70.2,
      changeKg: sufficient ? -1.3 : null,
      direction: sufficient ? 'DOWN' : null,
      points: sufficient
          ? [
              WeightLog(logDate: addDays(to, -10), weightKg: 71.5),
              WeightLog(logDate: to, weightKg: 70.2),
            ]
          : [WeightLog(logDate: to, weightKg: 70.2)],
    );
  }
}

class FakeDashboardApi implements DashboardApi {
  FakeDashboardApi(this.json);

  final Map<String, dynamic> json;

  @override
  Future<Dashboard> get(DateTime date) async => Dashboard.fromJson(json);
}

List<Override> phase4Overrides({
  FakeAuth? auth,
  FakeHealthApi? health,
  FakeProgressApi? progress,
  FakeWeightApi? weight,
  FakeDashboardApi? dashboard,
  MemoryDraftStore? drafts,
  FakeInsightApi? insight,
}) => [
  authControllerProvider.overrideWith(() => auth ?? FakeAuth()),
  // Trang chủ có thẻ đánh giá AI: luôn dùng fake để test không gọi mạng.
  insightApiProvider.overrideWithValue(insight ?? FakeInsightApi()),
  if (health != null) healthApiProvider.overrideWithValue(health),
  if (progress != null) progressApiProvider.overrideWithValue(progress),
  if (weight != null) weightApiProvider.overrideWithValue(weight),
  if (dashboard != null) dashboardApiProvider.overrideWithValue(dashboard),
  if (drafts != null) onboardingDraftStoreProvider.overrideWithValue(drafts),
];

/// Riverpod import giữ cho các test dùng ProviderScope.
typedef Scope = ProviderScope;
