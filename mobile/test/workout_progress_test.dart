import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/workout/log/application/log_draft.dart';
import 'package:mobile/features/workout/log/data/log_api.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/log/presentation/log_detail_page.dart';
import 'package:mobile/features/workout/log/presentation/log_form_page.dart';
import 'package:mobile/features/workout/progress/data/progress_api.dart';
import 'package:mobile/features/workout/progress/data/progress_models.dart';
import 'package:mobile/features/workout/progress/presentation/progress_section.dart';
import 'package:mobile/features/workout/progress/presentation/record_widgets.dart';
import 'package:mobile/features/workout/progress/presentation/records_page.dart';

class _SignedIn extends AuthController {
  @override
  Future<AuthState> build() async => const Authenticated(
    AuthUser(
      id: 'u1',
      email: 'a@example.com',
      fullName: 'A',
      role: 'USER',
      hasHealthProfile: false,
    ),
  );
}

Map<String, dynamic> _logJson({
  bool free = true,
  int revision = 3,
  List<Map<String, dynamic>>? records,
  bool withNewFields = true,
}) => {
  'id': 'l1',
  'scheduleId': free ? null : 's1',
  'workoutDate': '2026-11-04',
  'workoutName': free ? 'Chiều tay' : 'Buổi A',
  'programName': free ? null : 'Giáo án A',
  'startedAt': '2026-11-04T11:00:00Z',
  'endedAt': '2026-11-04T11:45:00Z',
  'note': 'ổn',
  'exerciseCount': 1,
  'setCount': 2,
  'totalReps': 18,
  'totalVolumeKg': 380.00,
  if (withNewFields) ...{
    'revision': revision,
    'updatedAt': '2026-11-04T12:00:00Z',
    'free': free,
    'records':
        records ??
        [
          {
            'exerciseId': 'e1',
            'exerciseName': 'Bench Press',
            'type': 'MAX_WEIGHT',
            'value': 62.5,
            'previousValue': 60.0,
          },
        ],
  },
  'exercises': [
    {
      'orderNo': 1,
      'exerciseId': 'e1',
      'exerciseName': 'Bench Press',
      'sets': [
        {'setNo': 1, 'reps': 10, 'weightKg': 60.0},
        {'setNo': 2, 'reps': 8, 'weightKg': 62.5},
      ],
    },
  ],
};

LogDetail _log({bool free = true, int revision = 3}) =>
    LogDetail.fromJson(_logJson(free: free, revision: revision));

class _FakeLogApi implements LogApi {
  _FakeLogApi(this.log);

  LogDetail log;
  final created = <Map<String, dynamic>>[];
  final updated = <Map<String, dynamic>>[];
  final deleted = <(String, int)>[];
  Object? updateError;
  Object? deleteError;

  @override
  Future<LogDetail> create(Map<String, dynamic> payload) async {
    created.add(payload);
    return log;
  }

  @override
  Future<LogDetail> update(String id, Map<String, dynamic> payload) async {
    updated.add(payload);
    final error = updateError;
    if (error != null) throw error;
    return log;
  }

  @override
  Future<void> delete(String id, int revision) async {
    deleted.add((id, revision));
    final error = deleteError;
    if (error != null) throw error;
  }

  @override
  Future<LogDetail> detail(String id) async => log;

  @override
  Future<LogPage> list({
    DateTime? from,
    DateTime? to,
    int page = 0,
    int size = 20,
  }) => throw UnimplementedError();
}

class _FakeProgressApi implements ProgressApi {
  _FakeProgressApi({
    this.points = const [],
    this.weighted = true,
    this.recordList = const [],
  });

  final List<ProgressPoint> points;
  final bool weighted;
  final List<WorkoutRecord> recordList;
  final queries = <(DateTime, DateTime)>[];

  @override
  Future<List<WorkoutRecord>> records() async => recordList;

  @override
  Future<ExerciseProgress> progress(
    String exerciseId, {
    required DateTime from,
    required DateTime to,
  }) async {
    queries.add((from, to));
    return ExerciseProgress(
      exerciseId: exerciseId,
      exerciseName: 'Bench Press',
      weighted: weighted,
      points: points,
    );
  }
}

ProgressPoint _point(String day, double kg, {double? oneRm, int reps = 18}) =>
    ProgressPoint(
      workoutDate: parseIsoDate(day),
      workoutLogId: 'log-$day',
      maxWeightKg: kg,
      est1RmKg: oneRm,
      volumeKg: kg * reps,
      totalReps: reps,
      setCount: 2,
    );

Widget _app(Widget home, {LogApi? logApi, ProgressApi? progressApi}) =>
    ProviderScope(
      overrides: [
        authControllerProvider.overrideWith(_SignedIn.new),
        if (logApi != null) logApiProvider.overrideWithValue(logApi),
        if (progressApi != null)
          progressApiProvider.overrideWithValue(progressApi),
      ],
      child: MaterialApp(home: home),
    );

void _tall(WidgetTester tester) {
  tester.view.physicalSize = const Size(1200, 6000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
}

void main() {
  group('Parse response mới (docs/42 §4)', () {
    test('Log tự do: programName null, free, revision, records', () {
      final log = LogDetail.fromJson(_logJson());
      final s = log.summary;
      expect(s.scheduleId, isNull);
      expect(s.programName, isNull);
      expect(s.free, isTrue);
      expect(s.sourceLabel, 'Tự do');
      expect(s.revision, 3);
      expect(s.updatedAt, DateTime.parse('2026-11-04T12:00:00Z').toLocal());
      expect(log.records, hasLength(1));
      final r = log.records.single;
      expect(r.type, RecordType.maxWeight);
      expect(r.value, 62.5);
      expect(r.previousValue, 60.0);
    });

    test('Log theo lịch giữ tên giáo án; response cũ không có trường mới vẫn parse', () {
      final withPlan = LogDetail.fromJson(_logJson(free: false));
      expect(withPlan.summary.free, isFalse);
      expect(withPlan.summary.sourceLabel, 'Giáo án A');

      final old = LogDetail.fromJson(_logJson(free: false, withNewFields: false));
      expect(old.summary.revision, 1);
      expect(old.summary.free, isFalse);
      expect(old.records, isEmpty);
    });

    test('Loại kỷ lục lạ bị bỏ qua, previousValue có thể null', () {
      final log = LogDetail.fromJson(
        _logJson(
          records: [
            {
              'exerciseId': 'e1',
              'exerciseName': 'Bench Press',
              'type': 'FASTEST_TIME',
              'value': 1,
            },
            {
              'exerciseId': 'e1',
              'exerciseName': 'Bench Press',
              'type': 'EST_1RM',
              'value': 83.33,
              'previousValue': null,
            },
          ],
        ),
      );
      expect(log.records.map((r) => r.type), [RecordType.est1Rm]);
      expect(log.records.single.previousValue, isNull);
    });

    test('workout-records: mảng trần và dạng bọc đều parse được', () {
      final row = {
        'exerciseId': 'e1',
        'exerciseName': 'Bench Press',
        'type': 'MAX_REPS',
        'value': 30,
        'achievedOn': '2026-11-03',
        'workoutLogId': 'l9',
      };
      final bare = parseWorkoutRecords([row]);
      expect(bare.single.type, RecordType.maxReps);
      expect(bare.single.achievedOn, DateTime.utc(2026, 11, 3));
      expect(bare.single.workoutLogId, 'l9');
      expect(parseWorkoutRecords({'items': [row]}), hasLength(1));
      expect(parseWorkoutRecords(null), isEmpty);
    });

    test('progress: điểm, est1RmKg null, weighted', () {
      final p = ExerciseProgress.fromJson({
        'exerciseId': 'e1',
        'exerciseName': 'Bench Press',
        'weighted': true,
        'points': [
          {
            'workoutDate': '2026-11-01',
            'workoutLogId': 'a',
            'maxWeightKg': 60,
            'est1RmKg': 80.0,
            'volumeKg': 1080.5,
            'totalReps': 18,
            'setCount': 2,
          },
          {
            'workoutDate': '2026-11-04',
            'workoutLogId': 'b',
            'maxWeightKg': 62.5,
            'est1RmKg': null,
            'volumeKg': 1000,
            'totalReps': 16,
            'setCount': 2,
          },
        ],
      });
      expect(p.weighted, isTrue);
      expect(p.points, hasLength(2));
      expect(p.points[0].maxWeightKg, 60.0);
      expect(p.points[1].est1RmKg, isNull);
      expect(ProgressMetric.est1Rm.valueOf(p.points[1]), isNull);
      expect(ProgressMetric.reps.valueOf(p.points[1]), 16.0);
    });
  });

  group('Bản nháp tự do và sửa', () {
    final now = DateTime(2026, 11, 4, 18, 5);

    LogDraft freeDraft() {
      final d = LogDraft.free(now: now, clientRequestId: 'req-1');
      final e = d.addExercise('e1', 'Bench Press');
      e.sets[0]
        ..reps = '10'
        ..weight = '60';
      return d;
    }

    test('Mặc định: tên "Tập tự do", hôm nay; thiếu bài → lỗi', () {
      final d = LogDraft.free(now: now);
      expect(d.workoutName, 'Tập tự do');
      expect(d.workoutDate, DateTime.utc(2026, 11, 4));
      expect(d.exercises, isEmpty);
      expect(d.validate()['exercises'], isNotNull);
    });

    test('Payload tự do: scheduleId null, clientRequestId giữ nguyên khi gửi lại', () {
      final d = freeDraft()..workoutName = '  Chiều tay  ';
      final first = d.toPayload(DateTime(2026, 11, 4, 18, 50));
      final retry = d.toPayload(DateTime(2026, 11, 4, 19, 30));
      expect(d.validate(), isEmpty);
      expect(first['scheduleId'], isNull);
      expect(first.containsKey('scheduleId'), isTrue);
      expect(first['clientRequestId'], 'req-1');
      expect(retry['clientRequestId'], 'req-1');
      expect(first['workoutName'], 'Chiều tay');
      expect(first['workoutDate'], '2026-11-04');
      expect(retry['endedAt'], first['endedAt']);
      expect(first['exercises'], [
        {
          'exerciseId': 'e1',
          'sets': [
            {'reps': 10, 'weightKg': 60.0},
          ],
        },
      ]);
    });

    test('Mỗi lần mở form sinh clientRequestId UUID v4 khác nhau', () {
      final a = LogDraft.free(now: now).clientRequestId!;
      final b = LogDraft.free(now: now).clientRequestId!;
      final uuid = RegExp(
        r'^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$',
      );
      expect(a, matches(uuid));
      expect(b, matches(uuid));
      expect(a, isNot(b));
    });

    test('Tên rỗng/quá dài và ngày ngoài 30 ngày bị chặn', () {
      final d = freeDraft();
      d.workoutName = '   ';
      expect(d.validate()['workoutName'], isNotNull);
      d.workoutName = 'x' * 101;
      expect(d.validate()['workoutName'], isNotNull);
      d.workoutName = 'ok';
      d.setWorkoutDate(DateTime.utc(2026, 11, 5));
      expect(d.validate()['workoutDate'], isNotNull);
      d.setWorkoutDate(DateTime.utc(2026, 10, 5));
      expect(d.validate()['workoutDate'], isNull);
      d.setWorkoutDate(DateTime.utc(2026, 10, 4));
      expect(d.validate()['workoutDate'], isNotNull);
    });

    test('Ngày đã qua không có giờ; quay lại hôm nay có lại giờ bắt đầu', () {
      final d = freeDraft();
      d.setWorkoutDate(DateTime.utc(2026, 11, 1));
      final past = d.toPayload(now);
      expect(past['workoutDate'], '2026-11-01');
      expect(past['startedAt'], isNull);
      expect(past['endedAt'], isNull);
      d.setWorkoutDate(DateTime.utc(2026, 11, 4));
      expect(d.toPayload(now)['startedAt'], now.toUtc().toIso8601String());
    });

    test('Sửa buổi tự do: nạp dữ liệu, gửi revision + tên, giữ giờ cũ, không clientRequestId', () {
      final d = LogDraft.fromLog(_log(), now: now);
      expect(d.isEdit, isTrue);
      expect(d.hasName, isTrue);
      expect(d.exercises.single.sets.map((s) => s.weight), ['60', '62,5']);
      expect(d.note, 'ổn');
      expect(d.validate(), isEmpty);
      d.workoutName = 'Tay sau';
      final p = d.toPayload(DateTime(2030, 1, 1));
      expect(p['revision'], 3);
      expect(p['workoutName'], 'Tay sau');
      expect(p.containsKey('clientRequestId'), isFalse);
      expect(p.containsKey('scheduleId'), isFalse);
      expect(p.containsKey('workoutDate'), isFalse);
      expect(p['startedAt'], '2026-11-04T11:00:00.000Z');
      expect(p['endedAt'], '2026-11-04T11:45:00.000Z');
      expect(p['note'], 'ổn');
      expect((p['exercises'] as List).single['sets'], [
        {'reps': 10, 'weightKg': 60.0},
        {'reps': 8, 'weightKg': 62.5},
      ]);
    });

    test('Sửa buổi theo lịch: không gửi workoutName; thêm bài mới được', () {
      final d = LogDraft.fromLog(_log(free: false), now: now);
      expect(d.hasName, isFalse);
      d.addExercise('e2', 'Squat').sets[0]
        ..reps = '5'
        ..weight = '100';
      final p = d.toPayload(now);
      expect(p.containsKey('workoutName'), isFalse);
      expect(p['revision'], 3);
      expect((p['exercises'] as List).map((e) => e['exerciseId']), [
        'e1',
        'e2',
      ]);
    });
  });

  group('Huy hiệu kỷ lục (PR)', () {
    testWidgets('Chi tiết log: huy hiệu cạnh bài lập kỷ lục kèm giá trị trước', (
      tester,
    ) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(const LogDetailPage(id: 'l1'), logApi: _FakeLogApi(_log())),
      );
      await tester.pumpAndSettle();
      expect(find.byType(RecordBadge), findsOneWidget);
      expect(
        find.textContaining('Kỷ lục mới', findRichText: true),
        findsOneWidget,
      );
      expect(
        find.textContaining(
          'Tạ cao nhất: 62,5 kg, trước 60 kg',
          findRichText: true,
        ),
        findsOneWidget,
      );
      expect(find.byKey(const Key('log-source')), findsOneWidget);
      expect(
        tester.widget<Text>(find.byKey(const Key('log-source'))).data,
        'Tự do',
      );
    });

    testWidgets('Không có records thì không có huy hiệu', (tester) async {
      _tall(tester);
      final log = LogDetail.fromJson(_logJson(records: []));
      await tester.pumpWidget(
        _app(const LogDetailPage(id: 'l1'), logApi: _FakeLogApi(log)),
      );
      await tester.pumpAndSettle();
      expect(find.byType(RecordBadge), findsNothing);
    });

    test('Văn bản kỷ lục theo vi-VN, bỏ "trước" khi không có giá trị cũ', () {
      const a = LogRecord(
        exerciseId: 'e',
        exerciseName: 'X',
        type: RecordType.est1Rm,
        value: 83.33,
        previousValue: 80,
      );
      expect(recordText(a), '1RM ước tính: 83,33 kg, trước 80 kg');
      const b = LogRecord(
        exerciseId: 'e',
        exerciseName: 'X',
        type: RecordType.maxReps,
        value: 30,
      );
      expect(recordText(b), 'Nhiều lần nhất: 30 lần');
    });

    testWidgets('Màn Kỷ lục cá nhân: nhóm theo bài; rỗng có nút Tập tự do', (
      tester,
    ) async {
      _tall(tester);
      final progress = _FakeProgressApi(
        recordList: [
          WorkoutRecord(
            exerciseId: 'e1',
            exerciseName: 'Bench Press',
            type: RecordType.maxWeight,
            value: 62.5,
            achievedOn: DateTime.utc(2026, 11, 4),
            workoutLogId: 'l1',
          ),
          WorkoutRecord(
            exerciseId: 'e1',
            exerciseName: 'Bench Press',
            type: RecordType.est1Rm,
            value: 79.17,
            achievedOn: DateTime.utc(2026, 11, 4),
            workoutLogId: 'l1',
          ),
        ],
      );
      await tester.pumpWidget(_app(const RecordsPage(), progressApi: progress));
      await tester.pumpAndSettle();
      expect(find.text('Bench Press'), findsOneWidget);
      expect(find.text('62,5 kg'), findsOneWidget);
      expect(find.text('79,17 kg'), findsOneWidget);
      expect(find.text('Tạ cao nhất · 04/11/2026'), findsOneWidget);

    });

    testWidgets('Màn Kỷ lục cá nhân rỗng có nút Tập tự do', (tester) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(const RecordsPage(), progressApi: _FakeProgressApi()),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('records-empty')), findsOneWidget);
      expect(find.byKey(const Key('records-free')), findsOneWidget);
    });
  });

  group('Biểu đồ tiến bộ', () {
    final fixedToday = DateTime(2026, 11, 10);

    testWidgets('Chưa có dữ liệu: màn trống có nút Tập tự do, không vẽ biểu đồ', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeProgressApi();
      await tester.pumpWidget(
        _app(
          Scaffold(
            body: SingleChildScrollView(
              child: ProgressSection(exerciseId: 'e1', clock: () => fixedToday),
            ),
          ),
          progressApi: api,
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('progress-empty')), findsOneWidget);
      expect(find.byKey(const Key('progress-free')), findsOneWidget);
      expect(find.byKey(const Key('progress-canvas')), findsNothing);
      // Mặc định 90 ngày: [to − 89, to].
      expect(api.queries.single, (
        DateTime.utc(2026, 8, 13),
        DateTime.utc(2026, 11, 10),
      ));
    });

    testWidgets('Có dữ liệu: vẽ biểu đồ, đổi chỉ số/khoảng, chạm chấm mở buổi tập', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeProgressApi(
        points: [
          _point('2026-11-01', 60, oneRm: 80),
          _point('2026-11-05', 62.5),
          _point('2026-11-09', 65, oneRm: 86.67),
        ],
      );
      final log = _FakeLogApi(_log());
      await tester.pumpWidget(
        _app(
          Scaffold(
            body: SingleChildScrollView(
              child: ProgressSection(exerciseId: 'e1', clock: () => fixedToday),
            ),
          ),
          progressApi: api,
          logApi: log,
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('progress-canvas')), findsOneWidget);
      expect(
        tester.widget<Text>(find.byKey(const Key('progress-summary'))).data,
        contains('3 buổi · mới nhất 65 kg · cao nhất 65 kg'),
      );

      // 1RM: buổi giữa không có giá trị nên không có chấm, tóm tắt chỉ tính 2 buổi có giá trị.
      await tester.tap(find.byKey(const Key('progress-metric-est1Rm')));
      await tester.pumpAndSettle();
      expect(
        tester.widget<Text>(find.byKey(const Key('progress-summary'))).data,
        contains('mới nhất 86,67 kg'),
      );

      await tester.tap(find.byKey(const Key('progress-range-30')));
      await tester.pumpAndSettle();
      expect(api.queries.last, (
        DateTime.utc(2026, 10, 12),
        DateTime.utc(2026, 11, 10),
      ));

      // Chạm giữa canvas không trúng chấm nào → không điều hướng.
      final canvas = find.byKey(const Key('progress-canvas'));
      final topLeft = tester.getTopLeft(canvas);
      await tester.tapAt(topLeft + const Offset(60, 12));
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsNothing);

      // Chạm đúng chấm cuối (09/11, 1RM 86,67; 28/29 bề ngang; trục Y 79..88): mở buổi tập.
      final size = tester.getSize(canvas);
      final x = 48 + (size.width - 48 - 12) * 28 / 29;
      final y = (size.height - 24) - (size.height - 24 - 10) * (86.67 - 79) / 9;
      await tester.tapAt(topLeft + Offset(x, y));
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsOneWidget);
    });

    testWidgets('Bài không tạ: chỉ có chỉ số Số lần', (tester) async {
      _tall(tester);
      final api = _FakeProgressApi(
        weighted: false,
        points: [
          ProgressPoint(
            workoutDate: DateTime.utc(2026, 11, 5),
            workoutLogId: 'a',
            maxWeightKg: 0,
            volumeKg: 0,
            totalReps: 30,
            setCount: 3,
          ),
        ],
      );
      await tester.pumpWidget(
        _app(
          Scaffold(
            body: SingleChildScrollView(
              child: ProgressSection(exerciseId: 'e1', clock: () => fixedToday),
            ),
          ),
          progressApi: api,
        ),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('progress-metric-maxWeight')), findsNothing);
      expect(find.byKey(const Key('progress-canvas')), findsOneWidget);
      expect(
        tester.widget<Text>(find.byKey(const Key('progress-summary'))).data,
        contains('mới nhất 30 lần'),
      );
    });
  });

  group('Form tự do, sửa, xóa', () {
    testWidgets('Tự do: tên mặc định, chưa chọn bài thì không gửi', (tester) async {
      _tall(tester);
      final api = _FakeLogApi(_log());
      await tester.pumpWidget(_app(const LogFormPage.free(), logApi: api));
      await tester.pumpAndSettle();
      final name = tester.widget<TextField>(find.byKey(const Key('log-name')));
      expect(name.controller!.text, 'Tập tự do');
      expect(find.byKey(const Key('log-empty-hint')), findsOneWidget);
      expect(find.byKey(const Key('log-date')), findsOneWidget);

      await tester.ensureVisible(find.byKey(const Key('log-submit')));
      await tester.tap(find.byKey(const Key('log-submit')));
      await tester.pumpAndSettle();
      expect(find.text('Chọn ít nhất một bài đã tập'), findsWidgets);
      expect(api.created, isEmpty);
    });

    testWidgets('Sửa: nạp dữ liệu, PUT kèm revision, đóng form trả true', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeLogApi(_log(revision: 4));
      bool? result;
      await tester.pumpWidget(
        _app(
          Builder(
            builder: (context) => Scaffold(
              body: TextButton(
                onPressed: () async => result = await Navigator.of(context)
                    .push<bool>(
                      MaterialPageRoute(
                        builder: (_) =>
                            LogFormPage.edit(log: _log(revision: 3)),
                      ),
                    ),
                child: const Text('mở form'),
              ),
            ),
          ),
          logApi: api,
        ),
      );
      await tester.tap(find.text('mở form'));
      await tester.pumpAndSettle();
      expect(find.text('Sửa: Chiều tay'), findsOneWidget);
      expect(find.text('Lưu thay đổi'), findsOneWidget);

      // Ô đầu tiên là tên buổi; hiệp 1 số lần = 10 đã nạp.
      final reps = tester.widget<TextField>(
        find.byType(TextField).at(1),
      );
      expect(reps.controller!.text, '10');
      await tester.enterText(find.byType(TextField).at(1), '12');
      await tester.pump();

      await tester.ensureVisible(find.byKey(const Key('log-submit')));
      await tester.tap(find.byKey(const Key('log-submit')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-confirm')));
      // Nút còn quay vòng tải trong lúc hộp chúc mừng mở nên không dùng pumpAndSettle.
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 400));

      expect(api.updated, hasLength(1));
      expect(api.updated.single['revision'], 3);
      expect(api.updated.single['workoutName'], 'Chiều tay');
      expect(
        (api.updated.single['exercises'] as List).single['sets'][0]['reps'],
        12,
      );
      // Log trả về có records → hộp chúc mừng rồi mới đóng form.
      expect(find.byKey(const Key('records-dialog')), findsOneWidget);
      await tester.tap(find.byKey(const Key('records-ok')));
      await tester.pumpAndSettle();
      expect(result, isTrue);
    });

    testWidgets('Sửa gặp 409 VERSION_CONFLICT: báo "đã được sửa ở nơi khác" rồi đóng', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeLogApi(_log())
        ..updateError = ApiException(
          'Xung đột phiên bản',
          statusCode: 409,
          code: 'VERSION_CONFLICT',
        );
      bool? result = true;
      await tester.pumpWidget(
        _app(
          Builder(
            builder: (context) => Scaffold(
              body: TextButton(
                onPressed: () async => result = await Navigator.of(context)
                    .push<bool>(
                      MaterialPageRoute(
                        builder: (_) => LogFormPage.edit(log: _log()),
                      ),
                    ),
                child: const Text('mở form'),
              ),
            ),
          ),
          logApi: api,
        ),
      );
      await tester.tap(find.text('mở form'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.byKey(const Key('log-submit')));
      await tester.tap(find.byKey(const Key('log-submit')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-confirm')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 400));
      expect(find.text('Buổi tập đã được sửa ở nơi khác'), findsOneWidget);
      await tester.tap(find.byKey(const Key('log-conflict-ok')));
      await tester.pumpAndSettle();
      expect(find.byType(LogFormPage), findsNothing);
      expect(result, isFalse);
    });

    testWidgets('Xóa log theo lịch: xác nhận nói rõ lịch quay về chưa tập, gửi đúng revision', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeLogApi(_log(free: false, revision: 5));
      await tester.pumpWidget(
        _app(
          Builder(
            builder: (context) => Scaffold(
              body: TextButton(
                onPressed: () => Navigator.of(context).push(
                  MaterialPageRoute(
                    builder: (_) => const LogDetailPage(id: 'l1'),
                  ),
                ),
                child: const Text('mở chi tiết'),
              ),
            ),
          ),
          logApi: api,
        ),
      );
      await tester.tap(find.text('mở chi tiết'));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-menu')));
      await tester.pumpAndSettle();
      expect(find.text('Sửa'), findsOneWidget);
      await tester.tap(find.byKey(const Key('log-delete')));
      await tester.pumpAndSettle();
      expect(find.textContaining('quay về "chưa tập"'), findsOneWidget);
      await tester.tap(find.byKey(const Key('log-delete-confirm')));
      await tester.pumpAndSettle();
      expect(api.deleted, [('l1', 5)]);
      // Đã quay về màn trước.
      expect(find.byType(LogDetailPage), findsNothing);
      expect(find.text('Đã xóa buổi tập'), findsOneWidget);
    });

    testWidgets('Xóa gặp 409: báo đã sửa ở nơi khác, ở lại màn chi tiết', (
      tester,
    ) async {
      _tall(tester);
      final api = _FakeLogApi(_log())
        ..deleteError = ApiException(
          'Xung đột phiên bản',
          statusCode: 409,
          code: 'VERSION_CONFLICT',
        );
      await tester.pumpWidget(
        _app(const LogDetailPage(id: 'l1'), logApi: api),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-menu')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-delete')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('log-delete-confirm')));
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsOneWidget);
      expect(
        find.text('Buổi tập đã được sửa ở nơi khác, đã tải lại'),
        findsOneWidget,
      );
    });
  });
}
