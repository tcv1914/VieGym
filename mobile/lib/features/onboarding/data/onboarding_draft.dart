import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../health/data/health_models.dart';

/// Nháp onboarding lưu cục bộ để thoát giữa chừng không mất (docs/52 D5). Các trường chưa chọn
/// là null; chiều cao/cân nặng có giá trị mặc định cho thước.
class OnboardingDraft {
  OnboardingDraft({
    this.step = 0,
    this.displayName,
    this.goal,
    this.gender,
    this.calculationSex,
    this.dateOfBirth,
    this.heightCm = 170,
    this.weightKg = 60,
    this.targetWeightKg,
    this.activityLevel,
    this.experience,
    List<String>? avoidFoods,
  }) : avoidFoods = avoidFoods ?? [];

  factory OnboardingDraft.fromJson(Map<String, dynamic> j) {
    T? pick<T extends Enum>(List<T> v, String key, String Function(T) of) {
      for (final e in v) {
        if (of(e) == j[key]) return e;
      }
      return null;
    }

    return OnboardingDraft(
      step: (j['step'] as num?)?.toInt() ?? 0,
      displayName: j['displayName'] as String?,
      goal: pick(FitnessGoal.values, 'goal', (e) => e.api),
      gender: pick(Gender.values, 'gender', (e) => e.api),
      calculationSex: pick(
        CalculationSex.values,
        'calculationSex',
        (e) => e.api,
      ),
      dateOfBirth: j['dateOfBirth'] == null
          ? null
          : DateTime.tryParse(j['dateOfBirth'] as String),
      heightCm: numOrNull(j['heightCm']) ?? 170,
      weightKg: numOrNull(j['weightKg']) ?? 60,
      targetWeightKg: numOrNull(j['targetWeightKg']),
      activityLevel: pick(ActivityLevel.values, 'activityLevel', (e) => e.api),
      experience: pick(
        TrainingExperience.values,
        'experience',
        (e) => e.api,
      ),
      avoidFoods: [for (final v in (j['avoidFoods'] as List? ?? const [])) '$v'],
    );
  }

  int step;
  String? displayName;
  FitnessGoal? goal;
  Gender? gender;
  CalculationSex? calculationSex;
  DateTime? dateOfBirth;
  double heightCm;
  double weightKg;
  double? targetWeightKg;
  ActivityLevel? activityLevel;
  TrainingExperience? experience;

  /// Món không ăn được; lưu vào `/preferences` sau khi tạo hồ sơ.
  List<String> avoidFoods;

  Map<String, Object?> toJson() => {
    'step': step,
    'displayName': displayName,
    'goal': goal?.api,
    'gender': gender?.api,
    'calculationSex': calculationSex?.api,
    'dateOfBirth': dateOfBirth == null ? null : formatApiDate(dateOfBirth!),
    'heightCm': heightCm,
    'weightKg': weightKg,
    'targetWeightKg': targetWeightKg,
    'activityLevel': activityLevel?.api,
    'experience': experience?.api,
    'avoidFoods': avoidFoods,
  };

  /// null nếu còn thiếu trường bắt buộc.
  HealthProfileInput? toInput() {
    if (dateOfBirth == null ||
        gender == null ||
        calculationSex == null ||
        goal == null ||
        activityLevel == null ||
        experience == null) {
      return null;
    }
    return HealthProfileInput(
      dateOfBirth: dateOfBirth!,
      gender: gender!,
      calculationSex: calculationSex!,
      heightCm: heightCm,
      currentWeightKg: weightKg,
      activityLevel: activityLevel!,
      fitnessGoal: goal!,
      trainingExperience: experience!,
      targetWeightKg: targetWeightKg,
    );
  }
}

abstract class OnboardingDraftStore {
  Future<OnboardingDraft?> load(String userId);
  Future<void> save(String userId, OnboardingDraft draft);
  Future<void> clear(String userId);
}

class SecureOnboardingDraftStore implements OnboardingDraftStore {
  final FlutterSecureStorage _storage = const FlutterSecureStorage();

  String _key(String userId) => 'onboarding_draft_$userId';

  @override
  Future<OnboardingDraft?> load(String userId) async {
    try {
      final text = await _storage.read(key: _key(userId));
      if (text == null) return null;
      return OnboardingDraft.fromJson(jsonDecode(text) as Map<String, dynamic>);
    } catch (_) {
      return null;
    }
  }

  @override
  Future<void> save(String userId, OnboardingDraft draft) async {
    try {
      await _storage.write(key: _key(userId), value: jsonEncode(draft.toJson()));
    } catch (_) {
      // Không lưu được nháp không được chặn onboarding.
    }
  }

  @override
  Future<void> clear(String userId) async {
    try {
      await _storage.delete(key: _key(userId));
    } catch (_) {}
  }
}

final onboardingDraftStoreProvider = Provider<OnboardingDraftStore>(
  (ref) => SecureOnboardingDraftStore(),
);
