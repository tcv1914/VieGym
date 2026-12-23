import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/format/date_format.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/auth/data/auth_models.dart';
import 'package:mobile/features/auth/data/auth_repository.dart';
import 'package:mobile/features/workout/log/data/log_api.dart';
import 'package:mobile/features/workout/log/data/log_models.dart';
import 'package:mobile/features/workout/log/presentation/log_detail_page.dart';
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

Map<String, dynamic> _logJson({List<Map<String, dynamic>>? records}) => {
  'workoutLogId': 'l1',
  'title': 'Buổi A',
  'startedAt': '2026-11-04T11:00:00Z',
  'completedAt': '2026-11-04T11:45:00Z',
  'durationSeconds': 2700,
  'totalVolumeKg': 380.0,
  'estimatedCaloriesKcal': null,
  'completedSets': 2,
  'plannedSets': 2,
  'personalRecords':
      records ??
      [
        {
          'exerciseId': 'e1',
          'exerciseName': 'Bench Press',
          'type': 'MAX_WEIGHT',
          'value': 62.5,
          'previousValue': 60.0,
          'isNew': true,
        },
      ],
  'exercises': [
    {
      'exerciseId': 'e1',
      'name': 'Bench Press',
      'sortOrder': 1,
      'exerciseVolumeKg': 380.0,
      'completed': true,
      'sets': [
        {'setNumber': 1, 'reps': 10, 'weightKg': 60.0, 'completed': true},
        {'setNumber': 2, 'reps': 8, 'weightKg': 62.5, 'completed': true},
      ],
    },
  ],
};

LogDetail _log() => LogDetail.fromJson(_logJson());

class _FakeLogApi implements LogApi {
  _FakeLogApi(this.log);

  LogDetail log;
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

/// Giả backend /personal-records: từ chối size > 100 như WorkoutLogService.MAX_PAGE_SIZE.
class _PagedRecordsAuth implements AuthRepository {
  _PagedRecordsAuth(this.pages);

  final List<List<Map<String, dynamic>>> pages;
  final paths = <String>[];

  @override
  Future<Object?> authorizedRequestJson(
    String method,
    String path, {
    Object? body,
    Duration timeout = const Duration(seconds: 1),
    Map<String, String>? headers,
  }) async {
    paths.add(path);
    final q = Uri.parse(path).queryParameters;
    final size = int.parse(q['size'] ?? '50');
    if (size < 1 || size > 100) {
      throw StateError('400 VALIDATION_ERROR size=$size');
    }
    final page = int.parse(q['page'] ?? '0');
    return {
      'content': page < pages.length ? pages[page] : const [],
      'page': page,
      'size': size,
      'hasNext': page + 1 < pages.length,
    };
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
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
    test(
      'Log finish: records theo §3, PR chỉ có huy hiệu khi có previousValue',
      () {
        final log = LogDetail.fromJson(_logJson());
        expect(log.title, 'Buổi A');
        expect(log.records, hasLength(1));
        final r = log.records.single;
        expect(r.type, RecordType.maxWeight);
        expect(r.value, 62.5);
        expect(r.previousValue, 60.0);
        expect(r.showBadge, isTrue);
      },
    );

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

    test('records(): size ≤ 100 và đọc hết mọi trang', () async {
      Map<String, dynamic> row(String id) => {
        'exerciseId': id,
        'exerciseName': 'Ex $id',
        'type': 'MAX_REPS',
        'value': 10,
        'achievedAt': '2026-11-03T10:00:00Z',
      };
      final auth = _PagedRecordsAuth([
        [row('e1'), row('e2')],
        [row('e3')],
      ]);
      final list = await ProgressApi(auth).records();
      expect(list.map((r) => r.exerciseId), ['e1', 'e2', 'e3']);
      expect(auth.paths, hasLength(2));
    });

    test('personal-records: ưu tiên nameVi, trống thì dùng exerciseName', () {
      final base = {
        'exerciseId': 'e1',
        'exerciseName': 'Bench Press',
        'type': 'MAX_WEIGHT',
        'value': 60,
        'achievedAt': '2026-11-03T10:00:00Z',
      };
      expect(
        parseWorkoutRecords([
          {...base, 'nameVi': 'Đẩy ngực ghế phẳng'},
        ]).single.exerciseName,
        'Đẩy ngực ghế phẳng',
      );
      expect(
        parseWorkoutRecords([
          {...base, 'nameVi': '  '},
        ]).single.exerciseName,
        'Bench Press',
      );
    });

    test('personal-records: mảng trần và dạng bọc đều parse được', () {
      final row = {
        'exerciseId': 'e1',
        'exerciseName': 'Bench Press',
        'type': 'MAX_REPS',
        'value': 30,
        'achievedAt': '2026-11-03',
        'previousValue': 28.5,
        'workoutLogId': 'l9',
      };
      final bare = parseWorkoutRecords([row]);
      expect(bare.single.type, PrType.maxReps);
      expect(bare.single.previousValue, 28.5);
      expect(bare.single.achievedOn, DateTime.utc(2026, 11, 3));
      expect(bare.single.workoutLogId, 'l9');
      expect(
        parseWorkoutRecords({
          'items': [row],
        }),
        hasLength(1),
      );
      // Loại lạ bị bỏ qua; MAX_VOLUME hợp lệ, previousValue null.
      final mixed = parseWorkoutRecords([
        {...row, 'type': 'WAT'},
        {...row, 'type': 'MAX_VOLUME', 'previousValue': null},
      ]);
      expect(mixed.single.type, PrType.maxVolume);
      expect(mixed.single.previousValue, isNull);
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

  group('Huy hiệu kỷ lục (PR)', () {
    testWidgets(
      'Chi tiết log: huy hiệu cạnh bài lập kỷ lục kèm giá trị trước',
      (tester) async {
        _tall(tester);
        await tester.pumpWidget(
          _app(const LogDetailPage(id: 'l1'), logApi: _FakeLogApi(_log())),
        );
        await tester.pumpAndSettle();
        expect(find.byKey(const Key('log-pr-card')), findsOneWidget);
        expect(
          find.textContaining('Tạ cao nhất: 62,5 kg (trước đó 60)'),
          findsOneWidget,
        );
      },
    );

    testWidgets('Không có records thì không có huy hiệu', (tester) async {
      _tall(tester);
      final log = LogDetail.fromJson(_logJson(records: []));
      await tester.pumpWidget(
        _app(const LogDetailPage(id: 'l1'), logApi: _FakeLogApi(log)),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('log-pr-card')), findsNothing);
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
            type: PrType.maxWeight,
            value: 62.5,
            previousValue: 60,
            achievedOn: DateTime.utc(2026, 11, 4),
            workoutLogId: 'l1',
          ),
          WorkoutRecord(
            exerciseId: 'e1',
            exerciseName: 'Bench Press',
            type: PrType.maxVolume,
            value: 500,
            achievedOn: DateTime.utc(2026, 11, 4),
            workoutLogId: 'l1',
          ),
        ],
      );
      await tester.pumpWidget(_app(const RecordsPage(), progressApi: progress));
      await tester.pumpAndSettle();
      expect(find.text('Bench Press'), findsOneWidget);
      expect(find.text('62,5 kg'), findsOneWidget);
      expect(find.text('500 kg'), findsOneWidget);
      expect(
        find.text('Tạ cao nhất · 04/11/2026 · trước 60 kg'),
        findsOneWidget,
      );
    });

    testWidgets('Màn Kỷ lục cá nhân: chạm dòng mở buổi đã lập kỷ lục', (
      tester,
    ) async {
      _tall(tester);
      final progress = _FakeProgressApi(
        recordList: [
          WorkoutRecord(
            exerciseId: 'e1',
            exerciseName: 'Bench Press',
            type: PrType.maxWeight,
            value: 62.5,
            achievedOn: DateTime.utc(2026, 11, 4),
            workoutLogId: 'l1',
          ),
        ],
      );
      await tester.pumpWidget(
        _app(
          const RecordsPage(),
          progressApi: progress,
          logApi: _FakeLogApi(_log()),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('records-row-e1-MAX_WEIGHT')));
      await tester.pumpAndSettle();
      expect(find.byType(LogDetailPage), findsOneWidget);
    });

    testWidgets('Màn Kỷ lục cá nhân rỗng', (tester) async {
      _tall(tester);
      await tester.pumpWidget(
        _app(const RecordsPage(), progressApi: _FakeProgressApi()),
      );
      await tester.pumpAndSettle();
      expect(find.byKey(const Key('records-empty')), findsOneWidget);
    });
  });

  group('Biểu đồ tiến bộ', () {
    final fixedToday = DateTime(2026, 11, 10);

    testWidgets(
      'Chưa có dữ liệu: màn trống có nút Tập tự do, không vẽ biểu đồ',
      (tester) async {
        _tall(tester);
        final api = _FakeProgressApi();
        await tester.pumpWidget(
          _app(
            Scaffold(
              body: SingleChildScrollView(
                child: ProgressSection(
                  exerciseId: 'e1',
                  clock: () => fixedToday,
                ),
              ),
            ),
            progressApi: api,
          ),
        );
        await tester.pumpAndSettle();
        expect(find.byKey(const Key('progress-empty')), findsOneWidget);
        expect(find.byKey(const Key('progress-canvas')), findsNothing);
        // Mặc định 90 ngày: [to − 89, to].
        expect(api.queries.single, (
          DateTime.utc(2026, 8, 13),
          DateTime.utc(2026, 11, 10),
        ));
      },
    );

    testWidgets(
      'Có dữ liệu: vẽ biểu đồ, đổi chỉ số/khoảng, chạm chấm mở buổi tập',
      (tester) async {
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
                child: ProgressSection(
                  exerciseId: 'e1',
                  clock: () => fixedToday,
                ),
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
        final y =
            (size.height - 24) - (size.height - 24 - 10) * (86.67 - 79) / 9;
        await tester.tapAt(topLeft + Offset(x, y));
        await tester.pumpAndSettle();
        expect(find.byType(LogDetailPage), findsOneWidget);
      },
    );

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
}
