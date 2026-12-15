import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/workout/program/application/program_draft.dart';
import 'package:mobile/features/workout/program/data/program_models.dart';

void main() {
  group('Builder giáo án (docs/53 D2–D3)', () {
    ProgramDraft draft() => ProgramDraft(
      name: 'PPL',
      programType: ProgramType.ppl,
      days: [
        DraftDay(
          name: 'Push',
          note: 'Nhẹ vai',
          exercises: [
            DraftExercise(
              exerciseId: 'e1',
              exerciseName: 'Bench',
              reps: '8',
              repsMax: '12',
              note: 'Dừng 1 giây',
            ),
            DraftExercise(
              exerciseId: 'e2',
              exerciseName: 'Chạy bộ',
              byDuration: true,
              duration: '600',
            ),
          ],
        ),
      ],
    );

    test('Body: loại, reps min–max, duration, note, sortOrder', () {
      final d = draft();
      expect(d.validate(), isEmpty);
      final json = d.toJson();
      expect(json['programType'], 'PPL');
      final day = (json['days'] as List).single as Map;
      expect(day['dayNumber'], 1);
      expect(day['note'], 'Nhẹ vai');
      final ex = day['exercises'] as List;
      expect(ex[0], containsPair('targetRepsMin', 8));
      expect(ex[0], containsPair('targetRepsMax', 12));
      expect(ex[0], containsPair('targetDurationSeconds', null));
      expect(ex[0], containsPair('note', 'Dừng 1 giây'));
      expect(ex[0], containsPair('sortOrder', 1));
      expect(ex[1], containsPair('targetRepsMin', null));
      expect(ex[1], containsPair('targetDurationSeconds', 600));
      expect(ex[1], containsPair('sortOrder', 2));
    });

    test('Max nhỏ hơn min và duration thiếu bị chặn đúng đường dẫn', () {
      final d = draft();
      d.days[0].exercises[0].repsMax = '5';
      d.days[0].exercises[1].duration = '';
      final errors = d.validate();
      expect(errors.containsKey('days[0].exercises[0].targetRepsMax'), isTrue);
      expect(
        errors.containsKey('days[0].exercises[1].targetDurationSeconds'),
        isTrue,
      );
    });

    test('Parse chi tiết: bài ẩn có cảnh báo', () {
      final e = ProgramExercise.fromJson({
        'id': 'we1',
        'sortOrder': 1,
        'exerciseId': 'e1',
        'exerciseName': 'Bench',
        'hidden': true,
        'warning': 'Bài đã bị ẩn',
        'targetSets': 3,
        'targetRepsMin': 8,
        'targetRepsMax': 12,
        'restSeconds': 90,
      });
      expect(e.exerciseActive, isFalse);
      expect(ProgramDraft.fromDetail(ProgramDetail(
        id: 'p',
        name: 'x',
        isTemplate: false,
        version: 2,
        days: [
          ProgramDay(id: 'd', dayOrder: 1, name: 'A', exercises: [e]),
        ],
      )).days[0].exercises[0].warning, 'Bài đã bị ẩn');
    });
  });
}
