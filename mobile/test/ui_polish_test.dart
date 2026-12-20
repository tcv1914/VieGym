import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/ui/ruler_picker.dart';

void main() {
  testWidgets('Thước: nút +/- đổi theo bước, nhập số tay, từ chối số ngoài khoảng', (
    tester,
  ) async {
    double value = 70;
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: StatefulBuilder(
            builder: (context, setState) => RulerPicker(
              min: 30,
              max: 300,
              step: 0.1,
              value: value,
              unit: 'kg',
              onChanged: (v) => setState(() => value = v),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.byKey(const Key('ruler-plus')));
    await tester.pump();
    expect(value, 70.1);
    await tester.tap(find.byKey(const Key('ruler-minus')));
    await tester.tap(find.byKey(const Key('ruler-minus')));
    await tester.pump();
    expect(value, 69.9);

    await tester.tap(find.byKey(const Key('ruler-edit')));
    await tester.pumpAndSettle();
    await tester.enterText(find.byKey(const Key('ruler-input')), '500');
    await tester.tap(find.text('Xong'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Nhập số từ'), findsOneWidget);
    await tester.enterText(find.byKey(const Key('ruler-input')), '82,5');
    await tester.tap(find.text('Xong'));
    await tester.pumpAndSettle();
    expect(value, 82.5);
  });
}
