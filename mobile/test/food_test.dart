import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:mobile/core/format/number_format.dart';
import 'package:mobile/core/network/api_client.dart';
import 'package:mobile/core/theme/app_theme.dart';
import 'package:mobile/features/auth/application/auth_controller.dart';
import 'package:mobile/features/nutrition/food/application/food_list_controller.dart';
import 'package:mobile/features/nutrition/food/data/food_api.dart';
import 'package:mobile/features/nutrition/food/data/food_models.dart';
import 'package:mobile/features/nutrition/food/presentation/food_detail_page.dart';
import 'package:mobile/features/nutrition/food/presentation/food_list_page.dart';
import 'package:mobile/features/nutrition/food/presentation/food_widgets.dart';

import 'catalog_fakes.dart';

/// Item `GET /foods` theo contract mới.
Map<String, dynamic> _food(
  String id, {
  num kcal = 450,
  bool estimated = false,
  bool favorite = false,
  num? grams = 350,
}) => {
  'id': id,
  'name': 'Phở bò $id',
  'category': 'Món nước',
  'legacyCategory': {'code': 'SOUP', 'name': 'Món nước'},
  'serving': {'amount': 1, 'unit': 'tô', 'gramsPerServing': grams},
  'nutritionPerServing': {
    'caloriesKcal': kcal,
    'proteinG': 25,
    'carbsG': 55.5,
    'fatG': 14,
  },
  'estimated': estimated,
  'favorite': favorite,
  'media': [],
};

const _categories = [
  {'code': 'SOUP', 'name': 'Món nước'},
  {'code': 'RICE', 'name': 'Cơm'},
];

Future<FoodApi> _foodApi(
  Future<http.Response> Function(http.Request) handler,
) async => FoodApi(
  await signedInRepository((request) async {
    if (request.url.path == '/api/v1/food-categories') return ok(_categories);
    return handler(request);
  }),
);

Widget _app(FoodApi api, Widget home) => ProviderScope(
  overrides: [
    authControllerProvider.overrideWith(SignedIn.new),
    foodApiProvider.overrideWithValue(api),
  ],
  child: MaterialApp(theme: AppTheme.light(), home: home),
);

void main() {
  group('Dữ liệu món', () {
    test(
      'Shape mới: serving, nutritionPerServing, estimated, category chuỗi',
      () {
        final f = FoodSummary.fromJson(
          _food('1', kcal: 355.3, estimated: true, favorite: true),
        );
        expect(f.kcal, 355.3);
        expect(f.carbs, 55.5);
        expect(f.categoryName, 'Món nước');
        expect(f.categoryCode, 'SOUP');
        expect(f.estimated, isTrue);
        expect(f.favorite, isTrue);
        expect(f.gramsPerServing, 350);
        expect(servingText(f), '1 tô (350 g)');
        expect(
          servingText(FoodSummary.fromJson(_food('2', grams: null))),
          '1 tô',
        );
      },
    );

    test('Shape cũ vẫn đọc được (kcalPerServing, dataQuality)', () {
      final f = FoodSummary.fromJson({
        'id': 'old',
        'code': 'VPF-1',
        'name': 'Cơm tấm',
        'category': {'code': 'RICE', 'name': 'Cơm'},
        'servingDescription': '1 đĩa',
        'servingSize': 500,
        'servingUnit': 'g',
        'kcalPerServing': 600,
        'proteinPerServing': 20,
        'carbsPerServing': 80,
        'fatPerServing': 18,
        'dataQuality': 'ESTIMATED',
      });
      expect(f.categoryName, 'Cơm');
      expect(f.kcal, 600);
      expect(f.estimated, isTrue);
      expect(servingText(f), '1 đĩa (500 g)');
    });

    test('Chi tiết: nameEn, dataSource, sourceNote', () {
      final d = FoodDetail.fromJson({
        ..._food('1'),
        'nameEn': 'Beef pho',
        'dataSource': 'Seed dataset',
        'sourceNote': 'Ước tính theo công thức',
      });
      expect(d.nameEn, 'Beef pho');
      expect(d.dataSource, 'Seed dataset');
      expect(d.sourceNote, 'Ước tính theo công thức');
    });

    test('Định dạng số gọn', () {
      expect(formatViCompact(314), '314');
      expect(formatViCompact(355.3), '355,3');
      expect(formatViCompact(12.25), '12,25');
      expect(formatViCompact(1200.5, maxDecimals: 1), '1.200,5');
    });

    test('Query gửi q + category, bỏ tham số trống', () {
      const q = FoodQuery(keyword: ' pho ', category: 'SOUP');
      expect(q.toQueryParameters(page: 0, size: 20), {
        'q': 'pho',
        'category': 'SOUP',
        'page': '0',
        'size': '20',
      });
      expect(const FoodQuery(keyword: 'pho '), const FoodQuery(keyword: 'pho'));
      expect(const FoodQuery().toQueryParameters(page: 1, size: 20), {
        'page': '1',
        'size': '20',
      });
    });
  });

  group('Danh sách món', () {
    ProviderContainer container(FoodApi api) {
      final c = ProviderContainer(
        overrides: [
          authControllerProvider.overrideWith(SignedIn.new),
          foodApiProvider.overrideWithValue(api),
        ],
      );
      addTearDown(c.dispose);
      return c;
    }

    test('Response của từ khóa cũ về muộn không ghi đè từ khóa mới', () async {
      final slow = Completer<http.Response>();
      final api = await _foodApi((request) {
        final q = request.url.queryParameters['q'];
        if (q == 'cu') return slow.future;
        return Future.value(ok(pageOf([_food(q ?? 'all')])));
      });
      final c = container(api);
      await c.read(authControllerProvider.future);
      c.listen(foodListProvider, (_, _) {});
      await pumpEventQueue();
      c.read(foodListProvider.notifier).setKeyword('cu');
      c.read(foodListProvider.notifier).setKeyword('moi');
      await pumpEventQueue();
      slow.complete(ok(pageOf([_food('cu')])));
      await pumpEventQueue();
      expect(c.read(foodListProvider).items.map((f) => f.id), ['moi']);
    });

    test('Lỗi trang sau giữ món cũ; thử lại không nhân đôi', () async {
      var fail = true;
      final api = await _foodApi((request) async {
        final page = request.url.queryParameters['page'];
        if (page == '0') {
          return ok(pageOf([_food('a'), _food('b')], total: 3, hasNext: true));
        }
        if (fail) {
          fail = false;
          throw http.ClientException('offline');
        }
        return ok(pageOf([_food('c')], page: 1, total: 3));
      });
      final c = container(api);
      await c.read(authControllerProvider.future);
      c.listen(foodListProvider, (_, _) {});
      await pumpEventQueue();
      final ctrl = c.read(foodListProvider.notifier);
      await ctrl.loadMore();
      expect(c.read(foodListProvider).items, hasLength(2));
      expect(c.read(foodListProvider).moreError, isA<NetworkException>());
      await Future.wait([ctrl.loadMore(), ctrl.loadMore()]);
      expect(c.read(foodListProvider).items.map((f) => f.id), ['a', 'b', 'c']);
    });

    test('Yêu thích món: lạc quan, lỗi thì hoàn tác', () async {
      final api = await _foodApi((request) async {
        if (request.url.path == '/api/v1/favorite-foods/f1') {
          expect(request.method, 'PUT');
          return apiError(404, 'FOOD_NOT_FOUND', 'Món không tồn tại');
        }
        return ok(pageOf([_food('f1')]));
      });
      final c = container(api);
      await c.read(authControllerProvider.future);
      final pending = c
          .read(foodFavoritesProvider.notifier)
          .toggle('f1', false);
      expect(c.read(foodFavoritesProvider), {'f1': true});
      await expectLater(pending, throwsA(isA<ApiException>()));
      expect(c.read(foodFavoritesProvider), isEmpty);
    });

    testWidgets(
      'Thẻ: kcal, P/C/F, nhãn "Giá trị tham khảo" chỉ khi estimated',
      (tester) async {
        late FoodApi api;
        await tester.runAsync(
          () async => api = await _foodApi(
            (request) async => ok(
              pageOf([_food('a', estimated: true), _food('b', kcal: 300)]),
            ),
          ),
        );
        await tester.pumpWidget(_app(api, const FoodListPage()));
        await tester.pumpAndSettle();

        expect(find.text('Phở bò a'), findsOneWidget);
        expect(find.text('Món nước · 1 tô (350 g)'), findsNWidgets(2));
        expect(find.text('Giá trị tham khảo'), findsOneWidget);
        expect(
          find.descendant(
            of: find.byKey(const Key('food-a')),
            matching: find.byKey(const Key('food-estimated')),
          ),
          findsOneWidget,
        );
        expect(find.text('25 g'), findsNWidgets(2));
        expect(find.byKey(const Key('food-basis-note')), findsOneWidget);
      },
    );

    testWidgets('Gõ tìm có debounce; chip nhóm món gửi category, trang 0', (
      tester,
    ) async {
      final params = <Map<String, String>>[];
      late FoodApi api;
      await tester.runAsync(
        () async => api = await _foodApi((request) async {
          params.add(request.url.queryParameters);
          return ok(
            pageOf(
              request.url.queryParameters['q'] == 'zzz' ? [] : [_food('a')],
            ),
          );
        }),
      );
      await tester.pumpWidget(_app(api, const FoodListPage()));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('food-category-RICE')));
      await tester.pumpAndSettle();
      expect(params.last['category'], 'RICE');
      expect(params.last['page'], '0');

      await tester.enterText(find.byKey(const Key('food-search')), 'z');
      await tester.pump(const Duration(milliseconds: 100));
      await tester.enterText(find.byKey(const Key('food-search')), 'zzz');
      await tester.pump(FoodListPage.searchDebounce);
      await tester.pumpAndSettle();
      expect(params.last['q'], 'zzz');
      expect(params.last['category'], 'RICE');
      expect(find.byKey(const Key('food-empty')), findsOneWidget);

      await tester.tap(find.byKey(const Key('food-clear-all')));
      await tester.pumpAndSettle();
      expect(params.last.containsKey('category'), isFalse);
      expect(find.text('Phở bò a'), findsOneWidget);
    });

    testWidgets('Tim trên thẻ gửi PUT; tab Yêu thích tải /favorite-foods', (
      tester,
    ) async {
      final calls = <String>[];
      late FoodApi api;
      await tester.runAsync(
        () async => api = await _foodApi((request) async {
          if (request.url.path == '/api/v1/favorite-foods/a') {
            calls.add(request.method);
            return noContent();
          }
          if (request.url.path == '/api/v1/favorite-foods') {
            calls.add('LIST');
            return ok(pageOf([_food('a', favorite: true)]));
          }
          return ok(pageOf([_food('a')]));
        }),
      );
      await tester.pumpWidget(_app(api, const FoodListPage()));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const Key('food-fav-a')));
      await tester.pumpAndSettle();
      expect(calls, ['PUT']);
      expect(
        find.descendant(
          of: find.byKey(const Key('food-fav-a')),
          matching: find.byIcon(Icons.favorite_rounded),
        ),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const Key('food-tab-favorites')));
      await tester.pumpAndSettle();
      expect(calls.last, 'LIST');
      expect(find.text('Phở bò a'), findsOneWidget);

      // Bỏ thích ngay trong tab: món biến mất, gửi DELETE.
      await tester.tap(find.byKey(const Key('food-fav-a')));
      await tester.pumpAndSettle();
      expect(calls, contains('DELETE'));
      expect(find.byKey(const Key('food-favorites-empty')), findsOneWidget);
    });
  });

  group('Chi tiết món', () {
    testWidgets('Khẩu phần, P/C/F, nhãn tham khảo, nguồn dữ liệu', (
      tester,
    ) async {
      late FoodApi api;
      await tester.runAsync(
        () async => api = await _foodApi(
          (request) async => ok({
            ..._food('1', estimated: true),
            'nameEn': 'Beef pho',
            'dataSource': 'Seed dataset',
            'sourceNote': 'Ước tính theo công thức chuẩn',
          }),
        ),
      );
      await tester.pumpWidget(
        _app(api, const FoodDetailPage(id: '1', title: 'Phở')),
      );
      await tester.pumpAndSettle();

      expect(find.text('Beef pho'), findsOneWidget);
      expect(find.text('Khẩu phần: 1 tô (350 g)'), findsOneWidget);
      expect(find.text('Giá trị tham khảo'), findsOneWidget);
      expect(find.byKey(const Key('food-estimated-note')), findsOneWidget);
      expect(find.text('25 g'), findsOneWidget);
      expect(find.text('55,5 g'), findsOneWidget);
      expect(find.text('Nguồn dữ liệu: Seed dataset'), findsOneWidget);
      expect(find.text('Ước tính theo công thức chuẩn'), findsOneWidget);
    });

    testWidgets('Món đã ẩn: báo lỗi và có nút thử lại', (tester) async {
      late FoodApi api;
      await tester.runAsync(
        () async => api = await _foodApi(
          (request) async =>
              apiError(404, 'FOOD_NOT_FOUND', 'Món ăn không còn khả dụng'),
        ),
      );
      await tester.pumpWidget(
        _app(api, const FoodDetailPage(id: '1', title: 'Phở')),
      );
      await tester.pumpAndSettle();
      expect(find.text('Món ăn không còn khả dụng'), findsOneWidget);
      expect(find.text('Thử lại'), findsOneWidget);
    });
  });
}
