import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/core/theme/app_theme.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/exercise/application/exercise_list_controller.dart';
import 'package:mobile/features/exercise/data/catalog_models.dart';
import 'package:mobile/features/exercise/data/exercise_api.dart';
import 'package:mobile/features/exercise/data/exercise_models.dart';
import 'package:mobile/features/exercise/presentation/equipment_selection_page.dart';
import 'package:mobile/features/exercise/presentation/exercise_list_page.dart';
import 'package:mobile/features/exercise/presentation/muscle_body_map.dart';
import 'package:mobile/features/workout/progress/data/progress_api.dart';
import 'package:mobile/features/workout/progress/data/progress_models.dart';

import 'catalog_fakes.dart';

/// Chi tiết bài có mục "Tiến bộ của bạn" gọi API riêng; ở đây chỉ cần chưa có dữ liệu.
class _NoProgressApi implements ProgressApi {
  @override
  Future<List<WorkoutRecord>> records() async => const [];

  @override
  Future<ExerciseProgress> progress(
    String exerciseId, {
    required DateTime from,
    required DateTime to,
  }) async => ExerciseProgress(
    exerciseId: exerciseId,
    exerciseName: exerciseId,
    weighted: false,
    points: const [],
  );
}

const _muscleGroups = [
  {
    'id': 'mg-chest',
    'code': 'CHEST',
    'name': 'Ngực',
    'nameEn': 'Chest',
    'region': 'CHEST',
  },
  {
    'id': 'mg-tri',
    'code': 'TRICEPS',
    'name': 'Tay sau',
    'nameEn': 'Triceps',
    'region': 'ARMS',
  },
];

const _equipment = [
  {'id': 'eq-bw', 'code': 'BODYWEIGHT', 'name': 'Không dụng cụ'},
  {'id': 'eq-db', 'code': 'DUMBBELL', 'name': 'Tạ đơn'},
  {'id': 'eq-bb', 'code': 'BARBELL', 'name': 'Tạ đòn'},
  {'id': 'eq-bench', 'code': 'BENCH', 'name': 'Ghế tập'},
  {'id': 'eq-band', 'code': 'RESISTANCE_BAND', 'name': 'Dây kháng lực'},
  {'id': 'eq-bar', 'code': 'PULL_UP_BAR', 'name': 'Xà đơn'},
];

/// Item `GET /exercises` theo contract mới (+ field cũ deprecated).
Map<String, dynamic> _item(String id, {bool favorite = false}) => {
  'id': id,
  'name': 'Bench Press $id',
  'nameVi': 'Đẩy ngực $id',
  'slug': 'bench-press-$id',
  'difficulty': 'BEGINNER',
  'movementPattern': 'HORIZONTAL_PUSH',
  'primaryMuscleGroups': [
    {'id': 'mg-chest', 'code': 'CHEST', 'name': 'Ngực'},
  ],
  'equipment': [
    {'id': 'eq-bb', 'code': 'BARBELL', 'name': 'Tạ đòn', 'required': true},
    {'id': 'eq-bench', 'code': 'BENCH', 'name': 'Ghế tập', 'required': true},
  ],
  'favorite': favorite,
  'media': [],
  'muscleGroup': 'CHEST',
  'legacyEquipment': 'BARBELL',
  'thumbnailUrl': null,
};

Map<String, dynamic> _detail(String id) => {
  ..._item(id),
  'description': 'Bài đẩy ngực cơ bản.',
  'instructionSteps': ['Nằm ngửa trên ghế', 'Hạ tạ chạm ngực', 'Đẩy tạ lên'],
  'commonMistakes': ['Nảy tạ khỏi ngực'],
  'commonMistakesText': 'Nảy tạ khỏi ngực',
  'instructions': 'Nằm ngửa trên ghế\nHạ tạ chạm ngực\nĐẩy tạ lên',
  'safetyNotes': ['Luôn có người hỗ trợ khi tập nặng'],
  'muscleGroups': [
    {'id': 'mg-chest', 'code': 'CHEST', 'name': 'Ngực', 'role': 'PRIMARY'},
    {'id': 'mg-tri', 'code': 'TRICEPS', 'name': 'Tay sau', 'role': 'SECONDARY'},
  ],
};

Future<ExerciseApi> _exerciseApi(
  Future<http.Response> Function(http.Request) handler,
) async => ExerciseApi(await signedInRepository(handler));

ProviderContainer _container(ExerciseApi api) {
  final container = ProviderContainer(
    overrides: [
      authControllerProvider.overrideWith(SignedIn.new),
      exerciseApiProvider.overrideWithValue(api),
    ],
  );
  addTearDown(container.dispose);
  return container;
}

/// Chờ đăng nhập giả xong và controller tải xong trang đầu.
Future<ProviderContainer> _ready(ExerciseApi api) async {
  final container = _container(api);
  await container.read(authControllerProvider.future);
  container.listen(exerciseListProvider, (_, _) {});
  await pumpEventQueue();
  return container;
}

/// Trả các route catalog chung; còn lại chuyển cho [rest].
Future<http.Response> Function(http.Request) _catalog(
  Future<http.Response> Function(http.Request) rest,
) => (request) async {
  switch (request.url.path) {
    case '/api/v1/muscle-groups':
      return ok(_muscleGroups);
    case '/api/v1/equipment':
      return ok(_equipment);
  }
  return rest(request);
};

void main() {
  test('Chỉ mở link YouTube chuẩn và giữ link khi đổi yêu thích', () {
    const link = 'https://www.youtube.com/watch?v=abc_DEF-123';
    final data = {..._detail('e1'), 'youtubeUrl': link};
    final detail = ExerciseDetail.fromJson(data);
    expect(detail.copyWith(favorite: true).youtubeUrl, link);
    data['youtubeUrl'] =
        'https://www.youtube.com.example.com/watch?v=abc_DEF-123';
    expect(ExerciseDetail.fromJson(data).youtubeUrl, isNull);
  });

  group('Model', () {
    test('Item: equipment là mảng, legacyEquipment giữ enum cũ', () {
      final e = ExerciseSummary.fromJson(_item('e1', favorite: true));
      expect(e.name, 'Bench Press e1');
      expect(e.nameVi, 'Đẩy ngực e1');
      expect(e.movementPattern, 'HORIZONTAL_PUSH');
      expect(e.primaryMuscleGroups.single.code, 'CHEST');
      expect(e.equipment.map((q) => q.code), ['BARBELL', 'BENCH']);
      expect(e.equipment.every((q) => q.required), isTrue);
      expect(e.legacyEquipment, 'BARBELL');
      expect(e.muscleGroup, 'CHEST');
      expect(e.favorite, isTrue);
    });

    test('Item shape cũ (equipment là chuỗi) vẫn đọc được', () {
      final e = ExerciseSummary.fromJson({
        'id': 'old',
        'name': 'Cũ',
        'muscleGroup': 'CHEST',
        'equipment': 'DUMBBELL',
        'difficulty': 'BEGINNER',
      });
      expect(e.equipment, isEmpty);
      expect(e.legacyEquipment, 'DUMBBELL');
      expect(e.favorite, isFalse);
    });

    test('Chi tiết: mảng JSONB bước/lỗi/an toàn, nhóm cơ theo role', () {
      final d = ExerciseDetail.fromJson(_detail('e1'));
      expect(d.steps, hasLength(3));
      expect(d.commonMistakes, ['Nảy tạ khỏi ngực']);
      expect(d.safetyNotes, ['Luôn có người hỗ trợ khi tập nặng']);
      expect(d.description, 'Bài đẩy ngực cơ bản.');
      expect(d.primaryMuscles.map((m) => m.code), ['CHEST']);
      expect(d.secondaryMuscles.map((m) => m.code), ['TRICEPS']);
      // Shape cũ: chuỗi mỗi dòng một bước.
      final old = ExerciseDetail.fromJson({
        ..._item('e2'),
        'instructions': 'Bước 1\n\n  Bước 2  \n',
        'commonMistakes': 'Lỗi A',
      });
      expect(old.steps, ['Bước 1', 'Bước 2']);
      expect(old.commonMistakes, ['Lỗi A']);
    });

    test('Thiết bị của tôi: đọc danh sách chọn và cờ onboarding', () {
      final p = EquipmentPreferences.fromJson({
        'selectedEquipmentIds': ['eq-db'],
        'onboardingCompleted': true,
        'equipment': [
          {
            'id': 'eq-bw',
            'code': 'BODYWEIGHT',
            'name': 'Không',
            'selected': false,
          },
          {
            'id': 'eq-db',
            'code': 'DUMBBELL',
            'name': 'Tạ đơn',
            'selected': true,
          },
        ],
      });
      expect(p.selectedEquipmentIds, {'eq-db'});
      expect(p.onboardingCompleted, isTrue);
      expect(p.equipment.last.selected, isTrue);
    });

    test('Body map có vùng vẽ cho 19 mã nhóm cơ (trừ CARDIO)', () {
      const codes = [
        'CHEST',
        'LATS',
        'UPPER_BACK',
        'LOWER_BACK',
        'TRAPS',
        'FRONT_DELTS',
        'SIDE_DELTS',
        'REAR_DELTS',
        'BICEPS',
        'TRICEPS',
        'FOREARMS',
        'ABS',
        'OBLIQUES',
        'QUADRICEPS',
        'HAMSTRINGS',
        'GLUTES',
        'CALVES',
        'ADDUCTORS',
        'ABDUCTORS',
      ];
      expect(MuscleBodyMap.drawableCodes.toSet(), codes.toSet());
    });
  });

  group('Controller', () {
    test(
      'Query mới: q, muscleGroupId, equipmentId, difficulty, compatible',
      () async {
        late Uri sent;
        final api = await _exerciseApi((request) async {
          sent = request.url;
          return ok(pageOf([]));
        });
        await api.search(
          const ExerciseQuery(
            keyword: '  đẩy ngực & 50% ',
            muscleGroupId: 'mg-chest',
            equipmentId: 'eq-db',
            difficulty: 'BEGINNER',
            compatibleOnly: true,
          ),
          page: 2,
        );
        expect(sent.path, '/api/v1/exercises');
        expect(sent.queryParameters, {
          'q': 'đẩy ngực & 50%',
          'muscleGroupId': 'mg-chest',
          'equipmentId': 'eq-db',
          'difficulty': 'BEGINNER',
          'compatibleWithMyEquipment': 'true',
          'page': '2',
          'size': '20',
        });
      },
    );

    test(
      'Response của truy vấn cũ về muộn không ghi đè truy vấn mới',
      () async {
        final slow = Completer<http.Response>();
        final api = await _exerciseApi((request) {
          final q = request.url.queryParameters['q'];
          if (q == 'cu') return slow.future;
          return Future.value(ok(pageOf([_item(q == 'moi' ? 'moi' : 'all')])));
        });
        final container = await _ready(api);
        final controller = container.read(exerciseListProvider.notifier);

        controller.setKeyword('cu');
        controller.setKeyword('moi');
        await pumpEventQueue();
        slow.complete(ok(pageOf([_item('cu')])));
        await pumpEventQueue();

        final state = container.read(exerciseListProvider);
        expect(state.query.keyword, 'moi');
        expect(state.items.map((e) => e.id), ['moi']);
      },
    );

    test('Lỗi tải trang sau giữ bài cũ; thử lại không nhân đôi', () async {
      var failNext = true;
      final api = await _exerciseApi((request) async {
        final page = int.parse(request.url.queryParameters['page']!);
        if (page == 0) {
          return ok(pageOf([_item('a'), _item('b')], total: 3, hasNext: true));
        }
        if (failNext) {
          failNext = false;
          throw http.ClientException('offline');
        }
        return ok(pageOf([_item('c')], page: 1, total: 3));
      });
      final container = await _ready(api);
      final controller = container.read(exerciseListProvider.notifier);

      await controller.loadMore();
      var state = container.read(exerciseListProvider);
      expect(state.items.map((e) => e.id), ['a', 'b']);
      expect(state.moreError, isA<NetworkException>());

      await Future.wait([controller.loadMore(), controller.loadMore()]);
      state = container.read(exerciseListProvider);
      expect(state.items.map((e) => e.id), ['a', 'b', 'c']);
      expect(state.moreError, isNull);
      expect(state.hasNext, isFalse);
    });

    test('Đổi bộ lọc tải lại từ trang 0 và bỏ danh sách cũ', () async {
      final pages = <String>[];
      final api = await _exerciseApi((request) async {
        final q = request.url.queryParameters;
        pages.add('${q['muscleGroupId']}:${q['page']}');
        return ok(pageOf([_item(q['muscleGroupId'] ?? 'all')], hasNext: true));
      });
      final container = await _ready(api);
      final controller = container.read(exerciseListProvider.notifier);
      await controller.loadMore();

      controller.setQuery(
        const ExerciseQuery().withFilters(muscleGroupId: 'mg-chest'),
      );
      expect(container.read(exerciseListProvider).items, isEmpty);
      await pumpEventQueue();

      expect(pages, ['null:0', 'null:1', 'mg-chest:0']);
      expect(container.read(exerciseListProvider).items.map((e) => e.id), [
        'mg-chest',
      ]);
    });

    test('Yêu thích: cập nhật lạc quan, lỗi thì hoàn tác và ném lỗi', () async {
      final gate = Completer<http.Response>();
      final calls = <String>[];
      final api = await _exerciseApi((request) {
        if (request.url.path.startsWith('/api/v1/favorite-exercises/')) {
          calls.add('${request.method} ${request.url.path}');
          return gate.future;
        }
        return Future.value(ok(pageOf([_item('e1')])));
      });
      final container = await _ready(api);
      final favorites = container.read(exerciseFavoritesProvider.notifier);

      final pending = favorites.toggle('e1', false);
      expect(container.read(exerciseFavoritesProvider), {'e1': true});
      await pumpEventQueue();
      expect(calls, ['PUT /api/v1/favorite-exercises/e1']);

      gate.complete(apiError(500, 'INTERNAL_ERROR', 'Lỗi máy chủ'));
      await expectLater(pending, throwsA(isA<ApiException>()));
      expect(container.read(exerciseFavoritesProvider), isEmpty);
    });

    test('Bỏ yêu thích gửi DELETE, thành công giữ giá trị mới', () async {
      final calls = <String>[];
      final api = await _exerciseApi((request) async {
        if (request.url.path.startsWith('/api/v1/favorite-exercises/')) {
          calls.add(request.method);
          return noContent();
        }
        return ok(pageOf([_item('e1', favorite: true)]));
      });
      final container = await _ready(api);
      final next = await container
          .read(exerciseFavoritesProvider.notifier)
          .toggle('e1', true);
      expect(next, isFalse);
      expect(calls, ['DELETE']);
      expect(container.read(exerciseFavoritesProvider), {'e1': false});
    });
  });

  group('Màn thư viện', () {
    Widget app(ExerciseApi api, {Widget home = const ExerciseListPage()}) =>
        ProviderScope(
          overrides: [
            authControllerProvider.overrideWith(SignedIn.new),
            exerciseApiProvider.overrideWithValue(api),
            progressApiProvider.overrideWithValue(_NoProgressApi()),
          ],
          child: MaterialApp(theme: AppTheme.light(), home: home),
        );

    void tall(WidgetTester tester) {
      tester.view.physicalSize = const Size(1080, 2400);
      tester.view.devicePixelRatio = 2.5;
      addTearDown(tester.view.reset);
    }

    testWidgets(
      'Thẻ hiện tên EN + VI, cơ chính, thiết bị; gõ tìm có debounce',
      (tester) async {
        final queries = <String?>[];
        late ExerciseApi api;
        final handler = _catalog((request) async {
          final q = request.url.queryParameters['q'];
          queries.add(q);
          return ok(pageOf(q == null ? [_item('e1')] : []));
        });

        await tester.runAsync(() async => api = await _exerciseApi(handler));
        await tester.pumpWidget(app(api));
        await tester.pumpAndSettle();
        expect(find.text('Bench Press e1'), findsOneWidget);
        expect(find.text('Đẩy ngực e1'), findsOneWidget);
        expect(find.text('Ngực'), findsOneWidget);
        expect(find.text('Tạ đòn'), findsOneWidget);
        expect(find.text('Ghế tập'), findsOneWidget);
        expect(find.text('Cơ bản'), findsOneWidget);

        await tester.enterText(find.byKey(const Key('exercise-search')), 'd');
        await tester.pump(const Duration(milliseconds: 100));
        await tester.enterText(find.byKey(const Key('exercise-search')), 'day');
        await tester.pump(ExerciseListPage.searchDebounce);
        await tester.pumpAndSettle();

        expect(queries, [null, 'day']);
        expect(find.text('Không tìm thấy bài tập phù hợp.'), findsOneWidget);

        await tester.tap(find.byKey(const Key('exercise-clear-all')));
        await tester.pumpAndSettle();
        expect(find.text('Bench Press e1'), findsOneWidget);
      },
    );

    testWidgets(
      'Công tắc "Phù hợp thiết bị của tôi" gửi compatibleWithMyEquipment',
      (tester) async {
        final params = <Map<String, String>>[];
        late ExerciseApi api;
        final handler = _catalog((request) async {
          params.add(request.url.queryParameters);
          return ok(pageOf([_item('e1')]));
        });
        await tester.runAsync(() async => api = await _exerciseApi(handler));
        await tester.pumpWidget(app(api));
        await tester.pumpAndSettle();

        await tester.tap(find.byKey(const Key('exercise-compatible')));
        await tester.pumpAndSettle();
        expect(params.last['compatibleWithMyEquipment'], 'true');
        expect(params.last['page'], '0');

        await tester.tap(find.byKey(const Key('exercise-compatible')));
        await tester.pumpAndSettle();
        expect(params.last.containsKey('compatibleWithMyEquipment'), isFalse);
      },
    );

    testWidgets(
      'Lọc nhóm cơ qua bộ lọc gửi muscleGroupId, hiện chip đang lọc',
      (tester) async {
        final params = <Map<String, String>>[];
        late ExerciseApi api;
        final handler = _catalog((request) async {
          params.add(request.url.queryParameters);
          return ok(pageOf([_item('e1')]));
        });
        await tester.runAsync(() async => api = await _exerciseApi(handler));
        await tester.pumpWidget(app(api));
        await tester.pumpAndSettle();

        await tester.tap(find.byKey(const Key('exercise-filter')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const Key('filter-muscle-mg-tri')));
        await tester.pump();
        await tester.tap(find.byKey(const Key('filter-apply')));
        await tester.pumpAndSettle();

        expect(params.last['muscleGroupId'], 'mg-tri');
        expect(find.widgetWithText(InputChip, 'Tay sau'), findsOneWidget);
      },
    );

    testWidgets('Bấm tim: tô ngay; server lỗi → trả lại và báo', (
      tester,
    ) async {
      final gate = Completer<http.Response>();
      late ExerciseApi api;
      final handler = _catalog((request) {
        if (request.url.path == '/api/v1/favorite-exercises/e1') {
          return gate.future;
        }
        return Future.value(ok(pageOf([_item('e1')])));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api));
      await tester.pumpAndSettle();

      final heart = find.byKey(const Key('exercise-fav-e1'));
      expect(
        find.descendant(
          of: heart,
          matching: find.byIcon(Icons.favorite_border_rounded),
        ),
        findsOneWidget,
      );
      await tester.tap(heart);
      await tester.pump();
      expect(
        find.descendant(
          of: heart,
          matching: find.byIcon(Icons.favorite_rounded),
        ),
        findsOneWidget,
      );

      gate.complete(apiError(503, 'SERVICE_UNAVAILABLE', 'Bảo trì'));
      await tester.pumpAndSettle();
      expect(
        find.descendant(
          of: heart,
          matching: find.byIcon(Icons.favorite_border_rounded),
        ),
        findsOneWidget,
      );
      expect(
        find.text('Chưa lưu được Yêu thích. Vui lòng thử lại.'),
        findsOneWidget,
      );
    });

    testWidgets('Tab Yêu thích tải /favorite-exercises; rỗng có hướng dẫn', (
      tester,
    ) async {
      final paths = <String>[];
      late ExerciseApi api;
      final handler = _catalog((request) async {
        paths.add(request.url.path);
        if (request.url.path == '/api/v1/favorite-exercises') {
          return ok(pageOf([]));
        }
        return ok(pageOf([_item('e1')]));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('exercise-tab-favorites')));
      await tester.pumpAndSettle();
      expect(paths, contains('/api/v1/favorite-exercises'));
      expect(find.byKey(const Key('exercise-favorites-empty')), findsOneWidget);
    });

    testWidgets('Chi tiết: các mục, minh họa nhóm cơ, bài thay thế', (
      tester,
    ) async {
      tall(tester);
      late ExerciseApi api;
      final handler = _catalog((request) async {
        switch (request.url.path) {
          case '/api/v1/exercises/e1':
            return ok(_detail('e1'));
          case '/api/v1/exercises/e1/alternatives':
            return ok([_item('alt1')]);
        }
        return ok(pageOf([_item('e1')]));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Bench Press e1'));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('exercise-name-en')), findsOneWidget);
      expect(find.byKey(const Key('exercise-name-vi')), findsOneWidget);
      expect(find.byKey(const Key('exercise-youtube')), findsNothing);
      expect(find.text('Đẩy ngang'), findsOneWidget);
      final map = tester.widget<MuscleBodyMap>(
        find.byKey(const Key('exercise-body-map')),
      );
      expect(map.primary, {'CHEST'});
      expect(map.secondary, {'TRICEPS'});
      expect(find.text('Mô tả'), findsOneWidget);
      expect(find.text('Hạ tạ chạm ngực'), findsOneWidget);
      expect(find.text('Nảy tạ khỏi ngực'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.byKey(const Key('exercise-safety')),
        300,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('Lưu ý an toàn'), findsOneWidget);
      expect(find.text('Luôn có người hỗ trợ khi tập nặng'), findsOneWidget);

      await tester.scrollUntilVisible(
        find.byKey(const Key('alternative-alt1')),
        300,
        scrollable: find.byType(Scrollable).last,
      );
      expect(find.text('Bench Press alt1'), findsOneWidget);

      // Quay lại vẫn còn danh sách, không tải lại từ đầu.
      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(find.text('Bench Press e1'), findsOneWidget);
    });

    testWidgets('Chi tiết có link YouTube: hiện nút mở video', (tester) async {
      tall(tester);
      late ExerciseApi api;
      final handler = _catalog((request) async {
        switch (request.url.path) {
          case '/api/v1/exercises/e1':
            return ok({
              ..._detail('e1'),
              'youtubeUrl': 'https://www.youtube.com/watch?v=abc_DEF-123',
            });
          case '/api/v1/exercises/e1/alternatives':
            return ok([]);
        }
        return ok(pageOf([_item('e1')]));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Bench Press e1'));
      await tester.pumpAndSettle();

      expect(find.byKey(const Key('exercise-youtube')), findsOneWidget);
      expect(find.text('Xem hướng dẫn trên YouTube'), findsOneWidget);
    });

    testWidgets('Bài đã ẩn khi mở chi tiết: báo không còn khả dụng', (
      tester,
    ) async {
      late ExerciseApi api;
      final handler = _catalog((request) async {
        if (request.url.path == '/api/v1/exercises/e1') {
          return apiError(
            404,
            'EXERCISE_NOT_FOUND',
            'Bài tập không tồn tại hoặc đã ngừng hiển thị',
          );
        }
        return ok(pageOf([_item('e1')]));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Bench Press e1'));
      await tester.pumpAndSettle();
      expect(
        find.text('Bài tập không tồn tại hoặc đã ngừng hiển thị'),
        findsOneWidget,
      );
      expect(find.text('Thử lại'), findsOneWidget);
    });

    Map<String, dynamic> prefs({
      bool completed = false,
      List<String> ids = const [],
    }) => {
      'selectedEquipmentIds': ids,
      'onboardingCompleted': completed,
      'equipment': [
        for (final e in _equipment) {...e, 'selected': ids.contains(e['id'])},
      ],
    };

    testWidgets('Chọn thiết bị: preset → PUT đúng danh sách id', (
      tester,
    ) async {
      tall(tester);
      final bodies = <Set<String>>[];
      late ExerciseApi api;
      final handler = _catalog((request) async {
        if (request.url.path == '/api/v1/preferences/equipment') {
          if (request.method == 'PUT') {
            final ids =
                ((jsonDecode(request.body) as Map)['equipmentIds'] as List)
                    .cast<String>();
            bodies.add(ids.toSet());
            return ok(prefs(completed: true, ids: ids));
          }
          return ok(prefs());
        }
        return ok(pageOf([]));
      });
      await tester.runAsync(() async => api = await _exerciseApi(handler));
      await tester.pumpWidget(app(api, home: const EquipmentSelectionPage()));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('preset-dumbbell-band')));
      await tester.pump();
      expect(find.text('Đã chọn 4'), findsOneWidget);
      await tester.tap(find.byKey(const Key('equipment-save')));
      await tester.pumpAndSettle();
      expect(bodies.single, {'eq-bw', 'eq-db', 'eq-band', 'eq-bench'});

      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(app(api, home: const EquipmentSelectionPage()));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('preset-home')));
      await tester.pump();
      // Bỏ một thiết bị riêng lẻ sau khi chọn gói.
      await tester.tap(find.byKey(const Key('equipment-PULL_UP_BAR')));
      await tester.pump();
      await tester.tap(find.byKey(const Key('equipment-save')));
      await tester.pumpAndSettle();
      expect(bodies.last, {'eq-bw', 'eq-band'});

      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(app(api, home: const EquipmentSelectionPage()));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const Key('preset-full-gym')));
      await tester.pump();
      await tester.tap(find.byKey(const Key('equipment-save')));
      await tester.pumpAndSettle();
      expect(bodies.last, {for (final e in _equipment) e['id']});
    });

    testWidgets(
      'Lần đầu vào khu tập: tự mở chọn thiết bị; Bỏ qua không lưu, không hỏi lại',
      (tester) async {
        var puts = 0;
        late ExerciseApi api;
        final handler = _catalog((request) async {
          if (request.url.path == '/api/v1/preferences/equipment') {
            if (request.method == 'PUT') puts++;
            return ok(prefs());
          }
          return ok(pageOf([]));
        });
        await tester.runAsync(() async => api = await _exerciseApi(handler));
        await tester.pumpWidget(
          app(
            api,
            home: Consumer(
              builder: (context, ref, _) => Scaffold(
                body: TextButton(
                  onPressed: () => maybeShowEquipmentOnboarding(context, ref),
                  child: const Text('Vào tập'),
                ),
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();

        await tester.tap(find.text('Vào tập'));
        await tester.pumpAndSettle();
        expect(find.byType(EquipmentSelectionPage), findsOneWidget);
        await tester.tap(find.byKey(const Key('equipment-skip')));
        await tester.pumpAndSettle();
        expect(find.byType(EquipmentSelectionPage), findsNothing);
        expect(puts, 0);

        await tester.tap(find.text('Vào tập'));
        await tester.pumpAndSettle();
        expect(find.byType(EquipmentSelectionPage), findsNothing);
      },
    );
  });
}
