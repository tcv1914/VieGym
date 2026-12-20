import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:mobile/core/network/api_client.dart';

ApiClient _client(http.Response Function(http.Request) h) =>
    ApiClient(MockClient((r) async => h(r)));

http.Response _json(int status, Object? body, {Map<String, String>? headers}) =>
    http.Response.bytes(
      body == null ? const [] : utf8.encode(jsonEncode(body)),
      status,
      headers: {'content-type': 'application/json', ...?headers},
    );

void main() {
  test('thành công: bóc data khỏi envelope', () async {
    final api = _client(
      (_) => _json(200, {
        'success': true,
        'message': 'OK',
        'data': {'a': 1},
      }),
    );
    expect(await api.getJson('/x'), {'a': 1});
  });

  test('thành công: data là mảng', () async {
    final api = _client(
      (_) => _json(200, {
        'success': true,
        'message': 'OK',
        'data': [1, 2],
      }),
    );
    expect(await api.requestJson('GET', '/x'), [1, 2]);
  });

  test('502 trả trang HTML → ApiException thân thiện, không FormatException', () async {
    final api = _client(
      (_) => http.Response.bytes(
        utf8.encode('<html><body><h1>502 Bad Gateway</h1></body></html>'),
        502,
        headers: {'content-type': 'text/html'},
      ),
    );
    await expectLater(
      api.request('GET', '/x'),
      throwsA(
        isA<ApiException>()
            .having((e) => e.statusCode, 'statusCode', 502)
            .having((e) => e.message, 'message', contains('Máy chủ đang bận')),
      ),
    );
  });

  test('204: không có body → null', () async {
    final api = _client((_) => _json(204, null));
    expect(await api.request('DELETE', '/x'), isNull);
  });

  test(
    'lỗi: parse errors → fieldErrors, data → details, correlationId',
    () async {
      final api = _client(
        (_) => _json(
          409,
          {
            'success': false,
            'code': 'WORKOUT_ALREADY_LOGGED',
            'message': 'Đã ghi',
            'data': {'workoutLogId': 'w1'},
            'errors': [
              {'field': 'sets', 'code': 'INVALID', 'message': 'Sai'},
            ],
            'correlationId': 'c-1',
            'timestamp': '2026-12-15T00:00:00Z',
          },
          headers: {'x-correlation-id': 'c-header'},
        ),
      );
      try {
        await api.request('POST', '/x', body: {});
        fail('phải ném ApiException');
      } on ApiException catch (e) {
        expect(e.statusCode, 409);
        expect(e.code, 'WORKOUT_ALREADY_LOGGED');
        expect(e.message, 'Đã ghi');
        expect(e.fieldErrors, {'sets': 'Sai'});
        expect(e.details['workoutLogId'], 'w1');
        expect(e.correlationId, 'c-1');
      }
    },
  );

  test(
    'lỗi: data null, thiếu correlationId trong body → lấy từ header',
    () async {
      final api = _client(
        (_) => _json(
          500,
          {
            'success': false,
            'code': 'INTERNAL',
            'message': 'Lỗi',
            'data': null,
          },
          headers: {'x-correlation-id': 'c-header'},
        ),
      );
      try {
        await api.getJson('/x');
        fail('phải ném ApiException');
      } on ApiException catch (e) {
        expect(e.details, isEmpty);
        expect(e.fieldErrors, isEmpty);
        expect(e.correlationId, 'c-header');
      }
    },
  );
}
