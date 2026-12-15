import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/format/number_format.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/health/data/health_api.dart';
import 'package:mobile/features/health/data/health_models.dart';
import 'package:mobile/features/profile/presentation/profile_page.dart';
import 'package:mobile/features/weight/data/weight_api.dart';
import 'package:mobile/features/weight/data/weight_models.dart';

import 'catalog_fakes.dart';
import 'phase4_fakes.dart';

void main() {
  testWidgets('Cập nhật cân nặng: PUT theo ngày, rồi tải lại trend và chỉ số', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(1080, 4800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final health = FakeHealthApi();
    final weight = FakeWeightApi();
    final container = ProviderContainer(
      overrides: phase4Overrides(
        health: health,
        weight: weight,
        progress: FakeProgressApi({
          'streak': {'currentDays': 0, 'longestDays': 0},
          'last7Days': [],
          'weekTotals': {'volumeKg': 0, 'durationMinutes': 0, 'workouts': 0},
        }),
      ),
    );
    addTearDown(container.dispose);
    await container.read(authControllerProvider.future);
    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: const MaterialApp(home: ProfilePage()),
      ),
    );
    await tester.pumpAndSettle();
    expect(weight.trendCalls, 1);
    expect(health.metricsCalls, 1);

    await tester.tap(find.byKey(const Key('profile-update-weight')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('weight-kg')), '70,2');
    await tester.tap(find.byKey(const Key('weight-save')));
    await tester.pumpAndSettle();

    expect(weight.puts, hasLength(1));
    expect(weight.puts.single.date, today());
    expect(weight.puts.single.kg, 70.2);
    expect(weight.trendCalls, 2);
    expect(health.metricsCalls, 2);
    expect(find.textContaining('tính lại BMI'), findsOneWidget);
  });

  test('WeightApi.put gọi PUT /weight-logs/{date} với body weightKg', () async {
    late String method;
    late String path;
    late Object? body;
    final repo = await signedInRepository((request) async {
      method = request.method;
      path = request.url.path;
      body = jsonDecode(request.body);
      return ok({
        'weightLog': {'loggedDate': '2026-12-15', 'weightKg': 70.2},
        'metricsUpdated': true,
        'metrics': {'bmi': 23.6, 'bmrKcal': 1645.1, 'tdeeKcal': 2550},
        'nutritionTargetChanged': false,
      });
    });
    final result = await WeightApi(repo).put(
      date: DateTime.utc(2026, 12, 15),
      weightKg: 70.2,
      note: ' sáng ',
    );
    expect(method, 'PUT');
    expect(path, '/api/v1/weight-logs/2026-12-15');
    expect(body, {'weightKg': 70.2, 'note': 'sáng'});
    expect(result.metricsUpdated, isTrue);
    expect(result.metrics!.bmi, 23.6);
  });

  test('Trend dưới 2 điểm: changeKg và direction null', () {
    final t = WeightTrend.fromJson({
      'days': 30,
      'from': '2026-11-16',
      'to': '2026-12-15',
      'startWeightKg': 70.2,
      'currentWeightKg': 70.2,
      'changeKg': null,
      'direction': null,
      'sufficientData': false,
      'points': [
        {'date': '2026-12-15', 'weightKg': 70.2},
      ],
    });
    expect(t.sufficientData, isFalse);
    expect(t.changeKg, isNull);
    expect(t.points.single.weightKg, 70.2);
  });

  group('HealthApi và định dạng', () {
    test('PUT /health/profile không gửi currentWeightKg', () async {
      late Map<String, dynamic> sent;
      late String method;
      final repo = await signedInRepository((request) async {
        method = request.method;
        sent = jsonDecode(request.body) as Map<String, dynamic>;
        return ok(completeResult());
      });
      final input = HealthProfileInput.fromJson(
        completeResult()['profile'] as Map<String, dynamic>,
      );
      await HealthApi(repo).update(input);
      expect(method, 'PUT');
      expect(sent.containsKey('currentWeightKg'), isFalse);
      expect(sent['trainingExperience'], 'INTERMEDIATE');
    });

    test('404 HEALTH_PROFILE_REQUIRED nghĩa là chưa có hồ sơ', () async {
      final repo = await signedInRepository(
        (_) async => apiError(404, 'HEALTH_PROFILE_REQUIRED', 'Chưa có'),
      );
      expect(await HealthApi(repo).fetchProfile(), isNull);
    });

    test('Số vi-VN', () {
      expect(formatVi(2791.6), '2.791,6');
      expect(parseViDecimal('170,5'), 170.5);
      expect(parseViDecimal('170,25'), isNull);
    });
  });
}
