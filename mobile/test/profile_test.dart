import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_theme.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/profile/presentation/profile_page.dart';

import 'phase4_fakes.dart';

Map<String, dynamic> _progress() {
  final t = today();
  return {
    'streak': {'currentDays': 4, 'longestDays': 9},
    'last7Days': [
      for (var i = 6; i >= 0; i--)
        {
          'date': isoDate(addDays(t, -i)),
          'volumeKg': 1000.0 + i * 100,
          'durationMinutes': 40,
          'workouts': 1,
          'isToday': i == 0,
        },
    ],
    'weekTotals': {'volumeKg': 8400.0, 'durationMinutes': 240, 'workouts': 6},
    'body': {'currentWeightKg': 70.2, 'targetWeightKg': 65.0, 'bmi': 23.59},
  };
}

Future<({FakeHealthApi health, FakeWeightApi weight})> _pump(
  WidgetTester tester, {
  bool sufficient = true,
  Size size = const Size(1080, 4800),
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final health = FakeHealthApi();
  final weight = FakeWeightApi(sufficient: sufficient);
  final container = ProviderContainer(
    overrides: phase4Overrides(
      health: health,
      weight: weight,
      progress: FakeProgressApi(_progress()),
    ),
  );
  addTearDown(container.dispose);
  await container.read(authControllerProvider.future);
  await tester.pumpWidget(
    UncontrolledProviderScope(
      container: container,
      child: MaterialApp(theme: AppTheme.light(), home: const ProfilePage()),
    ),
  );
  await tester.pumpAndSettle();
  return (health: health, weight: weight);
}

Color? _barColor(WidgetTester tester, DateTime date) {
  final box = tester.widget<DecoratedBox>(
    find.byKey(Key('volume-bar-${isoDate(date)}')),
  );
  return (box.decoration as BoxDecoration).color;
}

void main() {
  testWidgets('Cuộn qua lịch sử cân nặng rồi trở về đầu hồ sơ', (tester) async {
    await _pump(tester, sufficient: false, size: const Size(360, 720));
    final list = find.byKey(const Key('profile-list'));
    final name = find.byKey(const Key('profile-name'));
    final security = find.byKey(const Key('settings-security'));
    expect(name.hitTestable(), findsOneWidget);
    for (final direction in [-1, 1]) {
      final target = direction < 0 ? security : name;
      for (var i = 0; i < 10 && target.hitTestable().evaluate().isEmpty; i++) {
        await tester.drag(list, Offset(0, direction * 300.0));
        await tester.pumpAndSettle();
      }
      expect(target.hitTestable(), findsOneWidget);
    }
  });

  testWidgets('Hiển thị chỉ số cơ thể, chuỗi và tổng tuần từ backend', (
    tester,
  ) async {
    await _pump(tester);
    expect(find.byKey(const Key('profile-name')), findsOneWidget);
    expect(tester.widget<Text>(find.byKey(const Key('stat-BMI'))).data, '23,59');
    expect(find.byKey(const Key('health-target-kcal')), findsOneWidget);
    expect(
      tester.widget<Text>(find.byKey(const Key('streak-current'))).data,
      '4 ngày',
    );
    expect(
      tester.widget<Text>(find.byKey(const Key('week-workouts'))).data,
      '6',
    );
    expect(
      tester.widget<Text>(find.byKey(const Key('profile-target-weight'))).data,
      '65,0 kg',
    );
    expect(find.byKey(const Key('settings-security')), findsOneWidget);
    expect(find.byKey(const Key('settings-health-edit')), findsOneWidget);
  });

  testWidgets('Cột khối lượng hôm nay được tô nổi, các ngày khác trung tính', (
    tester,
  ) async {
    await _pump(tester);
    expect(_barColor(tester, today()), AppColors.primary);
    expect(_barColor(tester, addDays(today(), -1)), isNot(AppColors.primary));
    expect(find.byKey(Key('volume-bar-${isoDate(addDays(today(), -6))}')),
        findsOneWidget);
  });

  testWidgets('Đủ dữ liệu: biểu đồ cân nặng 30 ngày', (tester) async {
    await _pump(tester);
    expect(find.byKey(const Key('weight-trend-change')), findsOneWidget);
    expect(find.byKey(const Key('weight-trend-insufficient')), findsNothing);
  });

  testWidgets('sufficientData=false: báo chưa đủ dữ liệu, không suy xu hướng', (
    tester,
  ) async {
    await _pump(tester, sufficient: false);
    expect(find.byKey(const Key('weight-trend-insufficient')), findsOneWidget);
    expect(find.textContaining('Chưa đủ dữ liệu'), findsWidgets);
    expect(find.byKey(const Key('weight-trend-change')), findsNothing);
  });
}
