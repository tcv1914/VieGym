import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/app/home_tab.dart';
import 'package:mobile/app/section_tabs.dart';
import 'package:mobile/core/ui/gym_ui.dart';

void main() {
  Future<ProviderContainer> pump(
    WidgetTester tester,
    PreferredSizeWidget tabs, {
    PreferredSizeWidget? bottom,
  }) async {
    final c = ProviderContainer();
    addTearDown(c.dispose);
    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: c,
        child: MaterialApp(
          home: Scaffold(
            appBar: GymAppBar(title: 'T', sectionTabs: tabs, bottom: bottom),
          ),
        ),
      ),
    );
    return c;
  }

  testWidgets('Tập luyện: chạm mục con đổi trainingTabProvider', (
    tester,
  ) async {
    final c = await pump(tester, const TrainingSectionTabs());
    expect(c.read(trainingTabProvider), TrainingTab.schedule);
    await tester.tap(find.byKey(const Key('section-exercises')));
    await tester.pump();
    expect(c.read(trainingTabProvider), TrainingTab.exercises);
    await tester.tap(find.byKey(const Key('section-programs')));
    await tester.pump();
    expect(c.read(trainingTabProvider), TrainingTab.programs);
  });

  testWidgets('Dinh dưỡng: chạm Món ăn đổi nutritionTabProvider', (
    tester,
  ) async {
    final c = await pump(tester, const NutritionSectionTabs());
    await tester.tap(find.byKey(const Key('section-foods')));
    await tester.pump();
    expect(c.read(nutritionTabProvider), NutritionTab.foods);
  });

  testWidgets('GymAppBar cộng chiều cao mục con và bottom riêng của màn', (
    tester,
  ) async {
    const extra = PreferredSize(
      preferredSize: Size.fromHeight(48),
      child: Text('date-bar'),
    );
    const bar = GymAppBar(
      title: 'T',
      sectionTabs: NutritionSectionTabs(),
      bottom: extra,
    );
    expect(
      bar.preferredSize.height,
      kToolbarHeight + GymSegmentBar.height + 48,
    );
    await pump(tester, const NutritionSectionTabs(), bottom: extra);
    expect(find.text('date-bar'), findsOneWidget);
    expect(find.text('Thực đơn'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
