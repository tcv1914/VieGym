import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

import '../config/app_config.dart';

/// Backend trả lỗi có mã (API_specs.md §1.5–§1.6).
class ApiException implements Exception {
  ApiException(
    this.message, {
    this.statusCode,
    this.code,
    this.fieldErrors = const {},
    this.details = const {},
    this.correlationId,
    this.retryAfterSeconds,
  });

  factory ApiException.fromResponse(
    int statusCode,
    Object? body, {
    String? correlationId,
    int? retryAfterSeconds,
  }) {
    if (body is Map<String, dynamic>) {
      final errors = body['errors'];
      final fields = <String, String>{};
      if (errors is List) {
        for (final e in errors) {
          if (e is Map && e['field'] != null) {
            fields.putIfAbsent(
              e['field'].toString(),
              () => (e['message'] ?? e['code'] ?? '').toString(),
            );
          }
        }
      }
      final details = body['data'];
      return ApiException(
        body['message'] as String? ?? 'Lỗi máy chủ ($statusCode)',
        statusCode: statusCode,
        code: body['code'] as String?,
        fieldErrors: fields,
        details: details is Map<String, dynamic> ? details : const {},
        correlationId: body['correlationId'] as String? ?? correlationId,
        retryAfterSeconds: retryAfterSeconds,
      );
    }
    return ApiException(
      'Máy chủ đang gặp sự cố (mã $statusCode), vui lòng thử lại sau.',
      statusCode: statusCode,
      correlationId: correlationId,
      retryAfterSeconds: retryAfterSeconds,
    );
  }

  final String message;
  final int? statusCode;
  final String? code;
  final Map<String, String> fieldErrors;

  /// `data` của body lỗi, cho các trường riêng của từng API (vd. `workoutLogId`).
  final Map<String, dynamic> details;

  /// Mã truy vết (body hoặc header `X-Correlation-Id`).
  final String? correlationId;

  /// Header `Retry-After` (giây) khi bị giới hạn tần suất (429).
  final int? retryAfterSeconds;

  @override
  String toString() => message;
}

/// Không tới được máy chủ (mất mạng, timeout). Khác lỗi do backend trả về:
/// không được coi là phiên đăng nhập hết hạn.
class NetworkException implements Exception {
  const NetworkException();

  @override
  String toString() => 'Không kết nối được máy chủ. Kiểm tra mạng và thử lại.';
}

class ApiClient {
  ApiClient(this._client);

  final http.Client _client;

  Future<Map<String, dynamic>> getJson(String path) async =>
      (await request('GET', path))!;

  /// Trả body JSON (null nếu 204). Không tự thử lại; việc đó do lớp gọi quyết định.
  Future<Map<String, dynamic>?> request(
    String method,
    String path, {
    Object? body,
    String? accessToken,
    Duration timeout = apiTimeout,
    Map<String, String>? headers,
  }) async => await requestJson(
    method,
    path,
    body: body,
    accessToken: accessToken,
    timeout: timeout,
    headers: headers,
  ) as Map<String, dynamic>?;

  /// Như [request] nhưng không ép kiểu body: dùng cho endpoint trả mảng JSON trần.
  Future<Object?> requestJson(
    String method,
    String path, {
    Object? body,
    String? accessToken,
    Duration timeout = apiTimeout,
    Map<String, String>? headers,
  }) async {
    final req = http.Request(method, Uri.parse('$apiBaseUrl$path'))
      ..headers['Accept'] = 'application/json';
    if (headers != null) req.headers.addAll(headers);
    if (body != null) {
      req.headers['Content-Type'] = 'application/json; charset=utf-8';
      req.body = jsonEncode(body);
    }
    if (accessToken != null) {
      req.headers['Authorization'] = 'Bearer $accessToken';
    }

    final http.Response response;
    try {
      response = await _client
          .send(req)
          .then(http.Response.fromStream)
          .timeout(timeout);
    } on TimeoutException {
      throw const NetworkException();
    } on SocketException {
      throw const NetworkException();
    } on http.ClientException {
      throw const NetworkException();
    }

    final Object? json;
    try {
      final text = utf8.decode(response.bodyBytes);
      json = text.isEmpty ? null : jsonDecode(text);
    } on FormatException {
      // Trang lỗi HTML của nginx/proxy (502/503...) hoặc body hỏng.
      throw ApiException(
        'Máy chủ đang bận, vui lòng thử lại sau',
        statusCode: response.statusCode,
        correlationId: response.headers['x-correlation-id'],
        retryAfterSeconds: int.tryParse(response.headers['retry-after'] ?? ''),
      );
    }
    if (response.statusCode >= 200 && response.statusCode < 300) {
      // Envelope {success, message, data}: trả riêng `data`; 204/body rỗng → null.
      if (json is Map<String, dynamic> && json['success'] is bool) {
        return json['data'];
      }
      return json;
    }
    throw ApiException.fromResponse(
      response.statusCode,
      json,
      correlationId: response.headers['x-correlation-id'],
      retryAfterSeconds: int.tryParse(response.headers['retry-after'] ?? ''),
    );
  }
}

final httpClientProvider = Provider<http.Client>((ref) {
  final client = http.Client();
  ref.onDispose(client.close);
  return client;
});

final apiClientProvider = Provider<ApiClient>(
  (ref) => ApiClient(ref.watch(httpClientProvider)),
);
